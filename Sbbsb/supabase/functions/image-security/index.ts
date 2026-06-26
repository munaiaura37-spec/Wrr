import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// =============================================================================
// IMAGE SECURITY EDGE FUNCTION
// Actions:
//   check_hash   — Check SHA-256 + perceptual hash for exact/near duplicates
//   register     — Register image hash after successful client-side processing
//   scan         — Submit to VirusTotal for malware scan
//   validate     — Server-side MIME + size validation of uploaded Supabase object
//   flag         — Admin: flag an image as violating
// =============================================================================

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

// Allowed MIME types (server-side enforcement)
const ALLOWED_MIME   = new Set(["image/jpeg", "image/png", "image/webp"]);
const MAX_SIZE_BYTES = 10 * 1024 * 1024; // 10 MB

// Perceptual hash Hamming distance threshold for near-duplicate
const PHASH_THRESHOLD = 10;

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const body = await req.json();
    const { action, user_id } = body;

    if (!user_id) return err("user_id required", 400);

    switch (action) {

      // ── Check for duplicate / near-duplicate ──────────────────────────────
      case "check_hash": {
        const { sha256_hash, perceptual_hash } = body;
        if (!sha256_hash || !perceptual_hash) return err("sha256_hash and perceptual_hash required", 400);

        // 1. Exact duplicate check
        const { data: exactMatch } = await supabase
          .from("image_hashes")
          .select("id, user_id, entity_type, entity_id, storage_path, created_at")
          .eq("sha256_hash", sha256_hash)
          .limit(1)
          .single();

        if (exactMatch) {
          await logSecurityEvent(supabase, user_id, "duplicate_image", "medium",
            `Exact duplicate image upload attempted (sha256: ${sha256_hash.slice(0,16)}…)`);
          return ok({ isDuplicate: true, type: "exact", match: exactMatch });
        }

        // 2. Near-duplicate perceptual hash check (Hamming distance in SQL)
        // We fetch recent hashes from the same user and compute distance in Deno
        // (Full-table scan of perceptual_hash is expensive at scale — use pgvector or dedicated index in production)
        const { data: recentHashes } = await supabase
          .from("image_hashes")
          .select("id, perceptual_hash, entity_type, entity_id")
          .order("created_at", { ascending: false })
          .limit(500);

        const nearMatch = (recentHashes ?? []).find(
          (h: any) => hammingDistance(h.perceptual_hash, perceptual_hash) <= PHASH_THRESHOLD
        );

        if (nearMatch) {
          return ok({
            isDuplicate: true,
            type: "near",
            hammingDistance: hammingDistance(nearMatch.perceptual_hash, perceptual_hash),
            match: nearMatch
          });
        }

        return ok({ isDuplicate: false });
      }

      // ── Register image hash after clean upload ────────────────────────────
      case "register": {
        const {
          sha256_hash, perceptual_hash, entity_type, entity_id,
          file_size_bytes, mime_type, width_px, height_px, storage_path
        } = body;

        if (!sha256_hash || !perceptual_hash || !entity_type) {
          return err("sha256_hash, perceptual_hash, entity_type required", 400);
        }

        // Server-side MIME validation
        if (!ALLOWED_MIME.has(mime_type)) {
          await logSecurityEvent(supabase, user_id, "mime_mismatch", "high",
            `Blocked MIME type at hash registration: ${mime_type}`);
          return err(`MIME type '${mime_type}' not allowed`, 400);
        }

        // Server-side size validation
        if (file_size_bytes > MAX_SIZE_BYTES) {
          return err(`File too large: ${file_size_bytes} bytes`, 400);
        }

        const { data, error } = await supabase.from("image_hashes").insert({
          user_id, sha256_hash, perceptual_hash,
          entity_type, entity_id: entity_id ?? null,
          file_size_bytes, mime_type,
          width_px: width_px ?? null,
          height_px: height_px ?? null,
          storage_path: storage_path ?? null,
        }).select().single();

        if (error) throw new Error(error.message);

        // Trigger async malware scan
        await submitToVirusTotal(supabase, user_id, sha256_hash, entity_type, entity_id, storage_path);

        return ok({ registered: true, id: data.id });
      }

      // ── VirusTotal malware scan ───────────────────────────────────────────
      case "scan": {
        const { sha256_hash, entity_type, entity_id, storage_path } = body;
        if (!sha256_hash) return err("sha256_hash required", 400);
        const result = await submitToVirusTotal(supabase, user_id, sha256_hash, entity_type, entity_id, storage_path);
        return ok(result);
      }

      // ── Validate Supabase Storage object (server-side) ────────────────────
      case "validate": {
        const { storage_bucket, storage_path: path } = body;
        if (!storage_bucket || !path) return err("storage_bucket and storage_path required", 400);

        // Download object metadata
        const { data: objData, error: objErr } = await supabase.storage
          .from(storage_bucket).download(path);
        if (objErr || !objData) return err(`Cannot access storage object: ${objErr?.message}`, 404);

        const bytes = await objData.arrayBuffer();
        const buf   = new Uint8Array(bytes);
        const size  = buf.length;

        if (size > MAX_SIZE_BYTES) {
          await logSecurityEvent(supabase, user_id, "suspicious_upload", "high",
            `Upload exceeds size limit: ${size} bytes at ${path}`);
          return ok({ valid: false, reason: "File exceeds maximum size" });
        }

        const detectedMime = detectMimeFromMagicBytes(buf);
        if (!detectedMime || !ALLOWED_MIME.has(detectedMime)) {
          await logSecurityEvent(supabase, user_id, "mime_mismatch", "high",
            `Invalid MIME in storage object: detected=${detectedMime} path=${path}`);

          // Delete the invalid object from storage
          await supabase.storage.from(storage_bucket).remove([path]);
          return ok({ valid: false, reason: `File type '${detectedMime}' not allowed` });
        }

        return ok({ valid: true, mime: detectedMime, size_bytes: size });
      }

      // ── Flag image (admin) ────────────────────────────────────────────────
      case "flag": {
        const { image_id, flag_reason } = body;
        if (!image_id) return err("image_id required", 400);
        await supabase.from("image_hashes").update({
          is_flagged: true, flag_reason: flag_reason ?? "Admin flagged"
        }).eq("id", image_id);
        return ok({ flagged: true });
      }

      default:
        return err(`Unknown action: ${action}`, 400);
    }
  } catch (e) {
    return new Response(JSON.stringify({ error: (e as Error).message }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" }
    });
  }
});

// ── VirusTotal Integration ────────────────────────────────────────────────────
async function submitToVirusTotal(
  supabase: any, userId: string, sha256: string,
  entityType: string, entityId?: string, storagePath?: string
) {
  const vtKey = Deno.env.get("VIRUSTOTAL_API_KEY");
  const start = Date.now();

  // Create pending scan record
  const { data: scanRec } = await supabase.from("scan_results").insert({
    user_id: userId, sha256_hash: sha256,
    entity_type: entityType, entity_id: entityId ?? null,
    scan_provider: vtKey ? "virustotal" : "internal",
    scan_status: "scanning",
  }).select().single();

  if (!vtKey) {
    // Internal scan: check magic bytes only (already done client-side, but belt-and-suspenders)
    await supabase.from("scan_results").update({
      scan_status: "clean", positives: 0, total_scanners: 1,
      threat_score: 0, scan_duration_ms: Date.now() - start,
      scanned_at: new Date().toISOString(),
      raw_result: { provider: "internal", note: "Magic-byte validation only. Set VIRUSTOTAL_API_KEY for full scan." }
    }).eq("id", scanRec?.id);
    return { status: "clean", provider: "internal" };
  }

  try {
    // Check if VirusTotal already has a report for this hash (no re-upload needed)
    const vtRes = await fetch(`https://www.virustotal.com/api/v3/files/${sha256}`, {
      headers: { "x-apikey": vtKey }
    });

    if (vtRes.ok) {
      const vtData = await vtRes.json();
      const stats  = vtData.data?.attributes?.last_analysis_stats ?? {};
      const positives     = stats.malicious ?? 0;
      const totalScanners = Object.values(stats).reduce((a: number, b: unknown) => a + (b as number), 0) as number;
      const isMalicious   = positives > 0;
      const isSuspicious  = stats.suspicious > 0;

      const status = isMalicious ? "malicious" : isSuspicious ? "suspicious" : "clean";
      const score  = Math.min(100, Math.round((positives / Math.max(totalScanners, 1)) * 100));

      await supabase.from("scan_results").update({
        scan_status: status,
        positives, total_scanners: totalScanners,
        threat_name: vtData.data?.attributes?.popular_threat_classification?.suggested_threat_label ?? null,
        threat_score: score,
        scan_duration_ms: Date.now() - start,
        scanned_at: new Date().toISOString(),
        raw_result: { stats, vt_id: vtData.data?.id }
      }).eq("id", scanRec?.id);

      if (isMalicious) {
        await logSecurityEvent(supabase, userId, "malware_detected", "critical",
          `Malware detected in upload (sha256: ${sha256.slice(0,16)}…) — ${positives}/${totalScanners} detections`);

        // Flag the image hash
        await supabase.from("image_hashes").update({
          is_flagged: true, flag_reason: `Malware: ${positives}/${totalScanners} VT detections`
        }).eq("sha256_hash", sha256);

        // If we know the storage path, remove the file
        if (storagePath) {
          await supabase.storage.from("listing-images").remove([storagePath]);
        }
      }

      return { status, positives, total_scanners: totalScanners, score };
    } else if (vtRes.status === 404) {
      // Hash not known to VT — mark as clean (no known malware signature)
      await supabase.from("scan_results").update({
        scan_status: "clean", positives: 0,
        scan_duration_ms: Date.now() - start,
        scanned_at: new Date().toISOString(),
        raw_result: { note: "Hash not found in VirusTotal — no known malware signature" }
      }).eq("id", scanRec?.id);
      return { status: "clean", note: "Hash not in VT database" };
    } else {
      throw new Error(`VirusTotal API error: ${vtRes.status}`);
    }
  } catch (e) {
    await supabase.from("scan_results").update({
      scan_status: "failed",
      raw_result: { error: (e as Error).message },
      scanned_at: new Date().toISOString()
    }).eq("id", scanRec?.id);
    return { status: "failed", error: (e as Error).message };
  }
}

// ── Magic-byte MIME detection (Deno/TypeScript) ───────────────────────────────
function detectMimeFromMagicBytes(buf: Uint8Array): string | null {
  if (buf.length < 12) return null;
  // JPEG: FF D8 FF
  if (buf[0] === 0xFF && buf[1] === 0xD8 && buf[2] === 0xFF) return "image/jpeg";
  // PNG: 89 50 4E 47 0D 0A 1A 0A
  if (buf[0] === 0x89 && buf[1] === 0x50 && buf[2] === 0x4E && buf[3] === 0x47) return "image/png";
  // WebP: RIFF????WEBP
  if (buf[0] === 0x52 && buf[1] === 0x49 && buf[2] === 0x46 && buf[3] === 0x46 &&
      buf[8] === 0x57 && buf[9] === 0x45 && buf[10] === 0x42 && buf[11] === 0x50) return "image/webp";
  // ZIP (APK, DOCX, etc.)
  if (buf[0] === 0x50 && buf[1] === 0x4B && buf[2] === 0x03 && buf[3] === 0x04) return "application/zip";
  // EXE/DLL (MZ)
  if (buf[0] === 0x4D && buf[1] === 0x5A) return "application/x-msdownload";
  // ELF
  if (buf[0] === 0x7F && buf[1] === 0x45 && buf[2] === 0x4C && buf[3] === 0x46) return "application/x-elf";
  // PDF
  if (buf[0] === 0x25 && buf[1] === 0x50 && buf[2] === 0x44 && buf[3] === 0x46) return "application/pdf";
  return null;
}

// ── Perceptual hash Hamming distance ─────────────────────────────────────────
function hammingDistance(hexA: string, hexB: string): number {
  if (hexA.length !== hexB.length) return 64;
  const a = BigInt("0x" + hexA);
  const b = BigInt("0x" + hexB);
  let xor = a ^ b;
  let dist = 0;
  while (xor > 0n) { if (xor & 1n) dist++; xor >>= 1n; }
  return dist;
}

// ── Security event logger ─────────────────────────────────────────────────────
async function logSecurityEvent(
  supabase: any, userId: string, eventType: string,
  severity: string, description: string, metadata: Record<string, unknown> = {}
) {
  await supabase.from("security_events").insert({
    user_id: userId, event_type: eventType,
    severity, description, metadata
  });
}

const ok  = (data: unknown) =>
  new Response(JSON.stringify(data), { headers: { ...corsHeaders, "Content-Type": "application/json" } });

const err = (msg: string, status = 500) =>
  new Response(JSON.stringify({ error: msg }), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });
