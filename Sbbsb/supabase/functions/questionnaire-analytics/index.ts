import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// QUESTIONNAIRE ANALYTICS EDGE FUNCTION
// Aggregates questionnaire responses into value insights:
//   - seller_satisfaction, buyer_satisfaction, marketplace_quality
//   - product_improvement, trust_issue
// Computes response rate, drop-off rate, avg rating, top complaints/requests.
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const { questionnaire_id, action } = await req.json();

    switch (action) {
      case "aggregate":
        await aggregateQuestionnaire(supabase, questionnaire_id);
        await updateValueInsights(supabase);
        return new Response(JSON.stringify({ ok: true }), {
          headers: { ...corsHeaders, "Content-Type": "application/json" }
        });

      case "global_insights":
        await updateValueInsights(supabase);
        return new Response(JSON.stringify({ ok: true }), {
          headers: { ...corsHeaders, "Content-Type": "application/json" }
        });

      case "get_summary":
        const summary = await getGlobalSummary(supabase);
        return new Response(JSON.stringify(summary), {
          headers: { ...corsHeaders, "Content-Type": "application/json" }
        });

      default:
        return new Response(JSON.stringify({ error: "unknown action" }), {
          status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
        });
    }
  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function aggregateQuestionnaire(supabase: any, questionnaireId: string) {
  if (!questionnaireId) return;

  // Get all responses for this questionnaire
  const { data: responses } = await supabase
    .from("questionnaire_responses")
    .select("*")
    .eq("questionnaire_id", questionnaireId);

  if (!responses?.length) return;

  // Compute avg rating
  const ratingResponses = responses.filter((r: any) => r.answer_rating != null);
  const avgRating = ratingResponses.length > 0
    ? ratingResponses.reduce((sum: number, r: any) => sum + r.answer_rating, 0) / ratingResponses.length
    : 0;

  // Get user state stats
  const { data: states } = await supabase
    .from("questionnaire_user_state")
    .select("status")
    .eq("questionnaire_id", questionnaireId);

  const statesArr = states ?? [];
  const totalShown     = statesArr.filter((s: any) => ["shown","completed","dismissed","snoozed"].includes(s.status)).length;
  const totalCompleted = statesArr.filter((s: any) => s.status === "completed").length;
  const totalDismissed = statesArr.filter((s: any) => s.status === "dismissed").length;
  const totalSnoozed   = statesArr.filter((s: any) => s.status === "snoozed").length;

  const responseRate = totalShown > 0 ? (totalCompleted / totalShown) * 100 : 0;
  const dropOffRate  = totalShown > 0 ? ((totalDismissed + totalSnoozed) / totalShown) * 100 : 0;

  // Extract text answers as complaints/requests
  const textAnswers = responses
    .filter((r: any) => r.answer_text && r.answer_text.length > 0)
    .map((r: any) => r.answer_text as string);

  const complaints = extractKeyPhrases(textAnswers, "complaint");
  const requests   = extractKeyPhrases(textAnswers, "request");

  // Update analytics summary
  await supabase.from("questionnaire_analytics_summary").upsert({
    questionnaire_id: questionnaireId,
    total_shown: totalShown,
    total_completed: totalCompleted,
    total_dismissed: totalDismissed,
    total_snoozed: totalSnoozed,
    response_rate: Math.round(responseRate * 100) / 100,
    drop_off_rate: Math.round(dropOffRate * 100) / 100,
    avg_rating: Math.round(avgRating * 100) / 100,
    common_complaints: complaints.slice(0, 10),
    feature_requests: requests.slice(0, 10),
    updated_at: new Date().toISOString()
  }, { onConflict: "questionnaire_id" });
}

async function updateValueInsights(supabase: any) {
  const period = new Date().toISOString().slice(0, 7); // YYYY-MM

  // Get all responses in this period
  const { data: allResponses } = await supabase
    .from("questionnaire_responses")
    .select("*, questionnaire_templates!inner(user_type, trigger_type)")
    .gte("created_at", `${period}-01T00:00:00Z`);

  if (!allResponses?.length) return;

  // Separate by user type
  const sellerResponses = allResponses.filter((r: any) => r.questionnaire_templates?.user_type === "seller");
  const buyerResponses  = allResponses.filter((r: any) => r.questionnaire_templates?.user_type === "buyer");

  const sellerAvgRating = computeAvgRating(sellerResponses);
  const buyerAvgRating  = computeAvgRating(buyerResponses);

  // YES/NO trust issue detection
  const trustIssueResponses = allResponses.filter((r: any) =>
    r.answer_bool === false &&
    r.question_text?.toLowerCase().includes("trust")
  );
  const trustIssueRate = allResponses.length > 0
    ? (trustIssueResponses.length / allResponses.length) * 100 : 0;

  // Collect all text answers
  const allTextAnswers = allResponses
    .filter((r: any) => r.answer_text?.length > 0)
    .map((r: any) => r.answer_text as string);

  const topComplaints = extractKeyPhrases(allTextAnswers, "complaint").slice(0, 5);
  const topRequests   = extractKeyPhrases(allTextAnswers, "request").slice(0, 5);

  // Seller satisfaction score (0-100)
  const sellerScore = ratingToScore(sellerAvgRating);

  // Buyer satisfaction score (0-100)
  const buyerScore = ratingToScore(buyerAvgRating);

  // Marketplace quality: combined score
  const allAvg = computeAvgRating(allResponses);
  const marketplaceScore = ratingToScore(allAvg) * (1 - trustIssueRate / 200);

  // Upsert all insight types
  const insightBase = { period, response_count: allResponses.length, top_complaints: topComplaints, top_requests: topRequests };

  const insights = [
    { insight_type: "seller_satisfaction",  score: sellerScore, avg_rating: sellerAvgRating },
    { insight_type: "buyer_satisfaction",   score: buyerScore,  avg_rating: buyerAvgRating },
    { insight_type: "marketplace_quality",  score: marketplaceScore, avg_rating: allAvg },
    { insight_type: "trust_issue",          score: trustIssueRate, avg_rating: 0 },
    { insight_type: "product_improvement",  score: 0, avg_rating: allAvg },
  ];

  for (const insight of insights) {
    await supabase.from("value_insights").insert({
      ...insightBase,
      ...insight,
      sentiment_positive: sellerAvgRating >= 3.5 ? 60 : 30,
      sentiment_negative: sellerAvgRating < 3 ? 60 : 20,
    });
  }
}

async function getGlobalSummary(supabase: any) {
  const { data: insights } = await supabase
    .from("value_insights")
    .select("*")
    .order("created_at", { ascending: false })
    .limit(50);

  const { data: analytics } = await supabase
    .from("questionnaire_analytics_summary")
    .select("*");

  const totalShown     = (analytics ?? []).reduce((sum: number, a: any) => sum + (a.total_shown ?? 0), 0);
  const totalCompleted = (analytics ?? []).reduce((sum: number, a: any) => sum + (a.total_completed ?? 0), 0);
  const avgResponseRate = totalShown > 0 ? (totalCompleted / totalShown) * 100 : 0;

  return {
    total_questionnaires: (analytics ?? []).length,
    total_responses: totalCompleted,
    avg_response_rate: Math.round(avgResponseRate * 100) / 100,
    insights: insights ?? [],
    analytics_summary: analytics ?? [],
  };
}

// ── Helpers ───────────────────────────────────────────────────────────────────

function computeAvgRating(responses: any[]): number {
  const rated = responses.filter(r => r.answer_rating != null);
  if (rated.length === 0) return 0;
  return rated.reduce((sum, r) => sum + r.answer_rating, 0) / rated.length;
}

function ratingToScore(avg: number): number {
  if (avg === 0) return 0;
  return Math.round(((avg - 1) / 4) * 100 * 100) / 100;
}

function extractKeyPhrases(texts: string[], type: "complaint" | "request"): string[] {
  // Simple keyword extraction — in production use NLP
  const complaintKeywords = ["issue","problem","difficult","hard","confusing","slow","bug","broken","can't","not working","missing","bad","poor","terrible","hate"];
  const requestKeywords   = ["add","want","need","wish","would be great","feature","please","could you","improve","better","should"];

  const keywords = type === "complaint" ? complaintKeywords : requestKeywords;
  const found: Map<string, number> = new Map();

  texts.forEach(text => {
    const lower = text.toLowerCase();
    keywords.forEach(kw => {
      if (lower.includes(kw)) {
        const sentences = text.split(/[.!?]/);
        const matching = sentences.find(s => s.toLowerCase().includes(kw));
        if (matching) {
          const trimmed = matching.trim().slice(0, 80);
          found.set(trimmed, (found.get(trimmed) ?? 0) + 1);
        }
      }
    });
  });

  // Sort by frequency
  return Array.from(found.entries())
    .sort((a, b) => b[1] - a[1])
    .map(([phrase]) => phrase);
}
