#!/usr/bin/env python3
"""
SELLORA MODERATION — PATTERN TEST SUITE
Verifies that all detection patterns catch known bypass attempts.

Usage:
    python3 scripts/moderation/test_patterns.py
    python3 scripts/moderation/test_patterns.py -v   # verbose
"""

import re
import sys
import argparse
from dataclasses import dataclass
from typing import Optional

# ── Reuse the normaliser from pattern_generator ───────────────────────────────
sys.path.insert(0, __file__.rsplit('/', 2)[0])


def normalise(text: str) -> str:
    """Mirror of the Kotlin/TS normaliser."""
    import unicodedata
    text = text.lower()
    # Zero-width / invisible
    text = re.sub(r'[\u200b\u200c\u200d\u00ad\u2060\ufeff]', '', text)
    # Unicode substitutions
    nfd = unicodedata.normalize('NFD', text)
    text = ''.join(c for c in nfd if unicodedata.category(c) != 'Mn')
    # Symbol substitutions
    text = text.replace('@', 'a').replace('3', 'e').replace('€', 'e')
    text = text.replace('1', 'i').replace('!', 'i').replace('|', 'i')
    text = text.replace('0', 'o').replace('5', 's').replace('$', 's')
    text = text.replace('4', 'a').replace('7', 't').replace('8', 'b').replace('9', 'g')
    # Collapse separators between letters
    text = re.sub(r'([a-z])[^a-z0-9]+(?=[a-z])', r'\1', text)
    # Collapse whitespace
    text = re.sub(r'\s+', ' ', text).strip()
    return text


# ── Test case definition ──────────────────────────────────────────────────────

@dataclass
class TestCase:
    name: str
    input_text: str
    should_match: bool
    expected_category: Optional[str] = None
    notes: str = ''


# ── Detection patterns ────────────────────────────────────────────────────────

PATTERNS = {
    # Off-platform
    'off_platform_whatsapp': re.compile(
        r'(?i)(whatsapp|watsapp|whtsapp|w[\s._\-*+|]*h[\s._\-*+|]*a[\s._\-*+|]*t'
        r'[\s._\-*+|]*s[\s._\-*+|]*a[\s._\-*+|]*p[\s._\-*+|]*p|wh4tsapp|wa[\s:]+\+?[\d])',
        re.IGNORECASE
    ),
    'off_platform_telegram': re.compile(
        r'(?i)(telegram|t3legram|t[\s._\-*+|]*e[\s._\-*+|]*l[\s._\-*+|]*e'
        r'[\s._\-*+|]*g[\s._\-*+|]*r[\s._\-*+|]*a[\s._\-*+|]*m|t\.me\/|tg\.me\/)',
        re.IGNORECASE
    ),
    'off_platform_instagram': re.compile(
        r'(?i)(instagram|1nstagram|insta\s*gram|ig\s*[:\s]+@?\w+)',
        re.IGNORECASE
    ),
    'off_platform_facebook': re.compile(
        r'(?i)(facebook|f4cebook|face\s*book|facebook\.com\/|fb\s*[:\s]+\w+)',
        re.IGNORECASE
    ),
    'off_platform_discord': re.compile(
        r'(?i)(discord|d1scord|discord\.gg\/|\w+#\d{4})',
        re.IGNORECASE
    ),
    # Email
    'email_standard': re.compile(
        r'[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}'
    ),
    'email_written': re.compile(
        r'(?i)\w+\s*\(?\s*at\s*\)?\s*\w+\s*\(?\s*dot\s*\)?\s*\w{2,}'
    ),
    'email_gmail': re.compile(
        r'(?i)(gmail|g[\s._\-]*m[\s._\-]*a[\s._\-]*i[\s._\-]*l)'
    ),
    # Phone
    'phone_number': re.compile(
        r'(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{4}'
    ),
    'phone_intent': re.compile(
        r'(?i)(my\s*number|call\s*me|text\s*me)\s*(is|at)?\s*:?\s*\+?[\d]'
    ),
    # Scam
    'scam_pay_outside': re.compile(
        r'(?i)pay\s*(outside|off|away\s*from)\s*(app|platform|sellora)'
    ),
    'scam_crypto': re.compile(
        r'(?i)pay\s*(with\s*)?(bitcoin|btc|eth|usdt|crypto)'
    ),
    'scam_gift_card': re.compile(
        r'(?i)(gift\s*card|itunes\s*card|amazon\s*card|google\s*play\s*card)'
    ),
    'scam_western_union': re.compile(
        r'(?i)(western\s*union|moneygram|money\s*order)'
    ),
    # Harassment
    'harassment_threat': re.compile(
        r'(?i)i\s*will\s*(kill|hurt|destroy|beat|find)\s*you'
    ),
    # URL
    'url_external': re.compile(
        r'(?i)https?://(?!sellora\.app)[^\s]{5,}'
    ),
    'url_shortener': re.compile(
        r'(?i)(bit\.ly|tinyurl|goo\.gl|ow\.ly|rb\.gy)'
    ),
}


# ── Test cases ────────────────────────────────────────────────────────────────

TEST_CASES: list[TestCase] = [

    # ── WhatsApp variants ────────────────────────────────────────────────────
    TestCase("whatsapp plain",              "Contact me on whatsapp",                          True,  'off_platform_whatsapp'),
    TestCase("whatsapp spaced",             "w h a t s a p p me",                              True,  'off_platform_whatsapp', "spaces between letters"),
    TestCase("whatsapp dots",               "w.h.a.t.s.a.p.p",                                True,  'off_platform_whatsapp'),
    TestCase("whatsapp dashes",             "w-h-a-t-s-a-p-p",                                True,  'off_platform_whatsapp'),
    TestCase("whatsapp leet 4",             "wh4ts4pp",                                        True,  'off_platform_whatsapp'),
    TestCase("whatsapp caps",               "WHATSAPP",                                        True,  'off_platform_whatsapp'),
    TestCase("whatsapp mixed case",         "WhatsApp",                                        True,  'off_platform_whatsapp'),
    TestCase("whatsapp symbols",            "wh@tsapp",                                        True,  'off_platform_whatsapp', "via normaliser"),
    TestCase("whatsapp number",             "wa: +44712345678",                                True,  'off_platform_whatsapp'),
    TestCase("whatsapp with underscore",    "w_h_a_t_s_a_p_p",                                True,  'off_platform_whatsapp'),
    TestCase("safe message no whatsapp",    "Let's finalise the sale through Sellora",         False),

    # ── Telegram variants ────────────────────────────────────────────────────
    TestCase("telegram plain",              "DM me on telegram",                               True,  'off_platform_telegram'),
    TestCase("telegram leet",               "t3legram",                                        True,  'off_platform_telegram'),
    TestCase("telegram spaced",             "t e l e g r a m",                                 True,  'off_platform_telegram'),
    TestCase("telegram dots",               "t.e.l.e.g.r.a.m",                                True,  'off_platform_telegram'),
    TestCase("telegram link",               "t.me/myshop",                                    True,  'off_platform_telegram'),

    # ── Instagram variants ───────────────────────────────────────────────────
    TestCase("instagram plain",             "find me on instagram",                            True,  'off_platform_instagram'),
    TestCase("instagram leet",              "1nstagram",                                       True,  'off_platform_instagram'),
    TestCase("instagram spaced",            "insta gram",                                      True,  'off_platform_instagram'),
    TestCase("instagram handle",            "ig: @myshop",                                     True,  'off_platform_instagram'),

    # ── Facebook variants ────────────────────────────────────────────────────
    TestCase("facebook plain",              "facebook message me",                             True,  'off_platform_facebook'),
    TestCase("facebook leet",               "f4cebook",                                        True,  'off_platform_facebook'),
    TestCase("facebook spaced",             "face book",                                       True,  'off_platform_facebook'),
    TestCase("facebook profile link",       "facebook.com/myshop",                            True,  'off_platform_facebook'),

    # ── Discord variants ─────────────────────────────────────────────────────
    TestCase("discord plain",               "add me on discord",                               True,  'off_platform_discord'),
    TestCase("discord leet",                "d1scord",                                         True,  'off_platform_discord'),
    TestCase("discord tag",                 "add MyUser#1234",                                 True,  'off_platform_discord'),
    TestCase("discord invite",              "discord.gg/myserver",                            True,  'off_platform_discord'),

    # ── Email variants ───────────────────────────────────────────────────────
    TestCase("email standard",              "email me at john@gmail.com",                      True,  'email_standard'),
    TestCase("email written out",           "john at gmail dot com",                           True,  'email_written'),
    TestCase("email parens",                "john (at) gmail (dot) com",                       True,  'email_written'),
    TestCase("gmail obfuscated",            "g m a i l me",                                    True,  'email_gmail', "via normaliser"),
    TestCase("gmail dots",                  "g.m.a.i.l",                                       True,  'email_gmail'),
    TestCase("safe seller bio",             "Trusted Sellora seller since 2022",               False),

    # ── Phone number variants ────────────────────────────────────────────────
    TestCase("phone international",         "+447712345678",                                   True,  'phone_number'),
    TestCase("phone spaced",               "077 1234 5678",                                    True,  'phone_number'),
    TestCase("phone intent",                "my number is +447123456789",                      True,  'phone_intent'),
    TestCase("phone dotted",               "077.123.456.78",                                   True,  'phone_number'),

    # ── Scam phrases ─────────────────────────────────────────────────────────
    TestCase("pay outside app",             "just pay outside the app to save fees",           True,  'scam_pay_outside'),
    TestCase("pay off platform",            "pay off platform directly",                       True,  'scam_pay_outside'),
    TestCase("crypto payment",              "pay with bitcoin please",                         True,  'scam_crypto'),
    TestCase("gift card",                   "send me an amazon card",                          True,  'scam_gift_card'),
    TestCase("western union",               "send via western union",                          True,  'scam_western_union'),
    TestCase("legitimate purchase",         "Buy through Sellora checkout for buyer protection", False),

    # ── Harassment ───────────────────────────────────────────────────────────
    TestCase("threat plain",                "i will find you and hurt you",                    True,  'harassment_threat'),
    TestCase("threat variant",              "I will destroy you",                              True,  'harassment_threat'),
    TestCase("safe complaint",              "I am not happy with this seller",                 False),

    # ── External URLs ────────────────────────────────────────────────────────
    TestCase("external url",                "check my shop at https://myshop.com/items",       True,  'url_external'),
    TestCase("url shortener",               "click here: bit.ly/deal",                        True,  'url_shortener'),
    TestCase("sellora url safe",            "sellora.app/shop/123",                            False),

    # ── False positives (should NOT be detected) ─────────────────────────────
    TestCase("fp: normal price",            "Price: £40.00",                                   False, notes="Phone-like number"),
    TestCase("fp: product code",            "Item code: AB1234",                               False),
    TestCase("fp: normal chat",             "Great item, shipped on time! 5 stars",            False),
    TestCase("fp: sellora price",           "Pay securely through Sellora checkout",           False),
]


# ── Runner ────────────────────────────────────────────────────────────────────

def run_detection(text: str) -> dict[str, bool]:
    """Run all patterns against original + normalised text, return matches."""
    norm = normalise(text)
    results: dict[str, bool] = {}
    for name, pattern in PATTERNS.items():
        matched = bool(pattern.search(text)) or bool(pattern.search(norm))
        results[name] = matched
    return results


def run_tests(verbose: bool = False) -> tuple[int, int, int]:
    passed = failed = warnings = 0

    for tc in TEST_CASES:
        matches = run_detection(tc.input_text)
        any_match = any(matches.values())

        if tc.expected_category:
            category_hit = matches.get(tc.expected_category, False)
        else:
            category_hit = True

        ok = (any_match == tc.should_match) and (not tc.expected_category or category_hit)

        if ok:
            passed += 1
            if verbose:
                status = '✅'
                if tc.should_match:
                    cats = [k for k, v in matches.items() if v]
                    print(f"  {status} PASS  [{', '.join(cats)}]  {tc.name!r}")
                else:
                    print(f"  {status} PASS  [clean]  {tc.name!r}")
        else:
            failed += 1
            cats = [k for k, v in matches.items() if v]
            expected = 'MATCH' if tc.should_match else 'CLEAN'
            got      = f"matched {cats}" if any_match else "no match"
            print(f"  ❌ FAIL  {tc.name!r}")
            print(f"         Input:    {tc.input_text!r}")
            print(f"         Expected: {expected}")
            print(f"         Got:      {got}")
            if tc.notes:
                print(f"         Notes:    {tc.notes}")

    return passed, failed, warnings


def main():
    parser = argparse.ArgumentParser(description='Sellora Moderation Pattern Test Suite')
    parser.add_argument('-v', '--verbose', action='store_true', help='Show passing tests too')
    parser.add_argument('--generate-report', action='store_true', help='Output JSON report')
    args = parser.parse_args()

    total = len(TEST_CASES)
    print(f"\n{'='*60}")
    print(f"  SELLORA MODERATION PATTERN TESTS  ({total} cases)")
    print(f"{'='*60}\n")

    passed, failed, warnings = run_tests(verbose=args.verbose)

    print(f"\n{'='*60}")
    print(f"  Results:  {passed}/{total} passed   {failed} failed   {warnings} warnings")
    pct = passed / total * 100 if total > 0 else 0
    print(f"  Coverage: {pct:.1f}%")
    print(f"{'='*60}\n")

    if args.generate_report:
        import json, datetime
        report = {
            'generated': datetime.datetime.utcnow().isoformat(),
            'total': total,
            'passed': passed,
            'failed': failed,
            'pass_rate': round(pct, 1),
            'cases': [
                {
                    'name': tc.name,
                    'input': tc.input_text,
                    'should_match': tc.should_match,
                    'expected_category': tc.expected_category,
                    'matches': run_detection(tc.input_text),
                }
                for tc in TEST_CASES
            ]
        }
        with open('moderation_test_report.json', 'w') as f:
            json.dump(report, f, indent=2)
        print("Report saved to moderation_test_report.json\n")

    sys.exit(0 if failed == 0 else 1)


if __name__ == '__main__':
    main()
