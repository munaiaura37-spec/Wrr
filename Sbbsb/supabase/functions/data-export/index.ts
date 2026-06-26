import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// DATA EXPORT EDGE FUNCTION (GDPR)
// Gathers all user data, produces a JSON bundle, stores download metadata.
// In production, upload JSON to Supabase Storage and return a signed URL.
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

    const { user_id, action } = await req.json();

    if (!user_id) {
      return new Response(JSON.stringify({ error: "user_id required" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    if (action === "status") {
      const { data } = await supabase
        .from("data_export_requests")
        .select("*")
        .eq("user_id", user_id)
        .order("requested_at", { ascending: false })
        .limit(1)
        .single();
      return new Response(JSON.stringify(data ?? {}), {
        headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // action === "request"
    // Check for recent export request (rate limit: 1 per 24h)
    const { data: recent } = await supabase
      .from("data_export_requests")
      .select("id, requested_at, status")
      .eq("user_id", user_id)
      .gte("requested_at", new Date(Date.now() - 86_400_000).toISOString())
      .limit(1)
      .single();

    if (recent && ["pending", "processing", "ready"].includes(recent.status)) {
      return new Response(JSON.stringify({ error: "Export already requested within 24 hours", existing: recent }), {
        status: 429, headers: { ...corsHeaders, "Content-Type": "application/json" }
      });
    }

    // Create export request record
    const { data: exportReq, error: reqErr } = await supabase
      .from("data_export_requests")
      .insert({
        user_id,
        status: "processing",
        requested_at: new Date().toISOString(),
      })
      .select()
      .single();

    if (reqErr) throw new Error(reqErr.message);

    // Gather all user data in parallel
    const exportData = await gatherUserData(supabase, user_id);

    // Serialize to JSON
    const json = JSON.stringify(exportData, null, 2);
    const bytes = new TextEncoder().encode(json).length;

    // In production: upload to Supabase Storage
    // const { data: uploadData } = await supabase.storage
    //   .from("data-exports").upload(`${user_id}/${exportReq.id}.json`, json, { contentType: "application/json" });
    // const { data: signedUrl } = await supabase.storage
    //   .from("data-exports").createSignedUrl(`${user_id}/${exportReq.id}.json`, 86400);

    // For now: embed as data URL (base64) — replace with signed URL in production
    const base64 = btoa(unescape(encodeURIComponent(json)));
    const downloadUrl = `data:application/json;base64,${base64}`;
    const expiresAt = new Date(Date.now() + 7 * 86_400_000).toISOString();

    // Update export record as ready
    await supabase.from("data_export_requests").update({
      status: "ready",
      download_url: downloadUrl,
      file_size_bytes: bytes,
      ready_at: new Date().toISOString(),
      expires_at: expiresAt,
    }).eq("id", exportReq.id);

    // Notify user
    await supabase.from("notifications").insert({
      user_id, type: "report_ready",
      title: "Your data export is ready",
      body: "Your Sellora data export has been prepared and is ready to download.",
      group_key: "reports", priority: "high"
    });

    // Log timeline event
    await supabase.from("activity_timeline").insert({
      user_id, event_type: "data_exported",
      title: "Data export requested",
      description: `Export ready — ${(bytes / 1024).toFixed(1)} KB`,
      is_admin_action: false
    });

    const result = {
      id: exportReq.id,
      user_id,
      status: "ready",
      download_url: downloadUrl,
      expires_at: expiresAt,
      file_size_bytes: bytes,
      ready_at: new Date().toISOString(),
    };

    return new Response(JSON.stringify(result), {
      headers: { ...corsHeaders, "Content-Type": "application/json" }
    });

  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

async function gatherUserData(supabase: any, userId: string) {
  // Fetch all user-associated data in parallel
  const [profile, trustScore, sellerLevel, listings, reviews, notifications,
         timeline, questResponses, exportRequests] = await Promise.all([
    supabase.auth.admin.getUserById(userId),
    supabase.from("trust_scores").select("*").eq("user_id", userId).single(),
    supabase.from("seller_trust_levels").select("*").eq("seller_id", userId).single(),
    supabase.from("listing_risk_logs").select("*").eq("seller_id", userId),
    supabase.from("review_risk_logs").select("*").eq("reviewer_id", userId),
    supabase.from("notifications").select("type,title,body,created_at").eq("user_id", userId).limit(500),
    supabase.from("activity_timeline").select("event_type,title,description,created_at").eq("user_id", userId).limit(500),
    supabase.from("questionnaire_responses").select("question_text,question_type,answer_text,answer_rating,answer_bool,created_at").eq("user_id", userId),
    supabase.from("data_export_requests").select("status,requested_at").eq("user_id", userId),
  ]);

  return {
    export_metadata: {
      generated_at: new Date().toISOString(),
      data_controller: "Sellora Ltd",
      format_version: "1.0",
      purpose: "GDPR Data Subject Access Request"
    },
    account: {
      email: profile.data?.user?.email,
      created_at: profile.data?.user?.created_at,
      updated_at: profile.data?.user?.updated_at,
      last_sign_in_at: profile.data?.user?.last_sign_in_at,
    },
    trust_score: trustScore.data ?? null,
    seller_level: sellerLevel.data ?? null,
    listings: listings.data ?? [],
    reviews_given: reviews.data ?? [],
    notifications: notifications.data ?? [],
    activity_timeline: timeline.data ?? [],
    questionnaire_responses: questResponses.data ?? [],
    export_history: exportRequests.data ?? [],
  };
}
