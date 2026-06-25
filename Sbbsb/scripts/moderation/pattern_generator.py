#!/usr/bin/env python3
"""
SELLORA MODERATION — PATTERN GENERATOR
Auto-generates obfuscation-resistant regex patterns and SQL seeds
for detection rules. Run this to expand the ruleset continuously.

Usage:
    python3 scripts/moderation/pattern_generator.py
    python3 scripts/moderation/pattern_generator.py --output sql --file out.sql
    python3 scripts/moderation/pattern_generator.py --output json
"""

import re
import json
import argparse
import itertools
from dataclasses import dataclass, field, asdict
from typing import Optional

# ── Leet / substitution maps ────────────────────────────────────────────────

LEET_MAP = {
    'a': ['a', '4', '@', 'á', 'à', 'â', 'ä', 'α', 'ä'],
    'b': ['b', '8', '6', 'β'],
    'c': ['c', '(', '<', '©', 'ç'],
    'd': ['d', 'đ'],
    'e': ['e', '3', '€', 'é', 'è', 'ê', 'ë'],
    'f': ['f', 'ƒ'],
    'g': ['g', '9', 'gee'],
    'h': ['h', '#'],
    'i': ['i', '1', '!', '|', 'l', 'í', 'ì', 'ï'],
    'j': ['j'],
    'k': ['k', 'κ'],
    'l': ['l', '1', '|', '!'],
    'm': ['m'],
    'n': ['n', 'η'],
    'o': ['o', '0', 'ö', 'ó', 'ò', 'ô', 'ø'],
    'p': ['p', 'ρ'],
    'q': ['q'],
    'r': ['r', 'я'],
    's': ['s', '5', '$', 'ś', 'š'],
    't': ['t', '7', '+'],
    'u': ['u', 'ü', 'ú', 'ù', 'µ'],
    'v': ['v', '\\/', '\\\\'],
    'w': ['w', 'vv', 'ω'],
    'x': ['x', '*', '×'],
    'y': ['y', 'γ'],
    'z': ['z', '2'],
}

SEPARATORS = [
    '',       # no separator
    r'[\s]?',             # optional space
    r'[\s._\-+*|]{0,2}', # common obfuscation chars
]


# ── Platform definitions ─────────────────────────────────────────────────────

@dataclass
class Platform:
    name: str
    aliases: list[str]
    category: str
    severity: int
    action: str = 'remove_message'
    extra_patterns: list[str] = field(default_factory=list)


PLATFORMS = [
    Platform('whatsapp', ['whatsapp', 'watsapp', 'whtsapp', 'whatapp', 'wapp'],
             'off_platform', 70,
             extra_patterns=[r'wa[\s:]+\+?[\d]', r'wh4ts4pp', r'w\.h\.a\.t\.s\.a\.p\.p']),
    Platform('telegram', ['telegram', 'tele gram', 't3legram', 'telegr'],
             'off_platform', 70,
             extra_patterns=[r't\.me\/\w+', r'tg\.me\/\w+', r'telegram\.me\/\w+']),
    Platform('instagram', ['instagram', '1nstagram', 'insta gram', 'instgrm'],
             'off_platform', 65,
             extra_patterns=[r'ig\s*[:\s]+@?\w+', r'instagram\s*[:\s]+@?\w+']),
    Platform('facebook', ['facebook', 'f4cebook', 'face book', 'faceb00k', 'fb'],
             'off_platform', 65,
             extra_patterns=[r'facebook\.com\/\w+', r'fb\s*[:\s]+\w+']),
    Platform('discord', ['discord', 'd1scord', 'discrd'],
             'off_platform', 65,
             extra_patterns=[r'discord\.gg\/\w+', r'\w+#\d{4}']),
    Platform('snapchat', ['snapchat', 'snap chat', 'snap'],
             'off_platform', 65),
    Platform('wechat', ['wechat', 'we chat', 'weixin'],
             'off_platform', 65),
    Platform('skype', ['skype', 'sk1pe', 'skyp'],
             'off_platform', 60,
             extra_patterns=[r'skype\s*[:\s]+\w+']),
    Platform('signal', ['signal', 'signal app'],
             'off_platform', 65),
    Platform('line', ['line', 'line id'],
             'off_platform', 60,
             extra_patterns=[r'line\s*id\s*[:\s]+\w+']),
]

EMAIL_PROVIDERS = ['gmail', 'yahoo', 'outlook', 'hotmail', 'protonmail', 'icloud']

SCAM_PHRASES = [
    ('pay outside app',     'pay\\s*(outside|off|away\\s*from)\\s*(app|platform|sellora)', 80),
    ('advance payment',     'advance\\s*pay|send\\s*deposit|upfront\\s*pay|pay\\s*first',  75),
    ('western union',       'western\\s*union|moneygram|money\\s*order',                    85),
    ('crypto payment',      'pay\\s*(with\\s*)?(bitcoin|btc|eth|usdt|crypto)',               80),
    ('gift card payment',   'gift\\s*card|itunes\\s*card|amazon\\s*card|google\\s*play\\s*card', 85),
    ('bank transfer only',  'bank\\s*transfer\\s*only|wire\\s*transfer\\s*only',             70),
    ('investment scam',     'guaranteed\\s*profit|investment\\s*opportunit|double\\s*your\\s*money', 80),
    ('verify account scam', 'verify\\s*your\\s*account|account\\s*verification\\s*required', 75),
    ('external link',       'bit\\.ly|tinyurl|goo\\.gl|ow\\.ly|rb\\.gy',                    75),
]


# ── Regex builders ───────────────────────────────────────────────────────────

def build_obfuscation_pattern(word: str, separator: str = r'[\s._\-+*|]{0,2}') -> str:
    """Build an obfuscation-resistant regex for a single word."""
    groups = []
    for char in word.lower():
        if char in LEET_MAP:
            alts = LEET_MAP[char]
            if len(alts) == 1:
                groups.append(re.escape(alts[0]))
            else:
                escaped = [re.escape(a) for a in alts]
                groups.append(f"(?:{'|'.join(escaped)})")
        else:
            groups.append(re.escape(char))
    return separator.join(groups)


def build_platform_patterns(platform: Platform) -> list[dict]:
    """Generate multiple regex patterns for a platform."""
    patterns = []

    for i, alias in enumerate(platform.aliases):
        # Simple keyword
        patterns.append({
            'key':      f'{platform.name}_kw_{i}',
            'pattern':  f'(?i)({"|".join(re.escape(a) for a in [alias] if a)})',
            'category': platform.category,
            'severity': platform.severity,
            'action':   platform.action,
            'desc':     f'{platform.name.title()} keyword variant {i}',
        })

    # Obfuscation patterns for the primary name
    primary = platform.aliases[0]
    if ' ' not in primary:
        for sep in [r'[\s._\-+*|]{0,2}', r'[\s]{0,3}']:
            pat = build_obfuscation_pattern(primary, separator=sep)
            patterns.append({
                'key':      f'{platform.name}_obf_{SEPARATORS.index(sep) if sep in SEPARATORS else len(patterns)}',
                'pattern':  f'(?i)({pat})',
                'category': platform.category,
                'severity': platform.severity,
                'action':   platform.action,
                'desc':     f'{platform.name.title()} obfuscated (separator={sep!r})',
            })

    # Extra patterns
    for j, extra in enumerate(platform.extra_patterns):
        patterns.append({
            'key':      f'{platform.name}_ext_{j}',
            'pattern':  f'(?i)({extra})',
            'category': platform.category,
            'severity': platform.severity,
            'action':   platform.action,
            'desc':     f'{platform.name.title()} extra pattern {j}',
        })

    return patterns


def build_email_patterns() -> list[dict]:
    patterns = [
        {
            'key':      'email_standard',
            'pattern':  r'[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}',
            'category': 'email', 'severity': 65, 'action': 'remove_message',
            'desc':     'Standard email address',
        },
        {
            'key':      'email_written_out',
            'pattern':  r'(?i)\w+\s*\(?\s*at\s*\)?\s*\w+\s*\(?\s*dot\s*\)?\s*\w{2,}',
            'category': 'email', 'severity': 70, 'action': 'remove_message',
            'desc':     'Email written out (john at gmail dot com)',
        },
        {
            'key':      'email_symbol_at',
            'pattern':  r'(?i)\w+[\s]*[@＠][\s]*\w+[\s]*[.·][\s]*\w{2,}',
            'category': 'email', 'severity': 65, 'action': 'remove_message',
            'desc':     'Email with symbol @ substitution',
        },
    ]
    for provider in EMAIL_PROVIDERS:
        obf = build_obfuscation_pattern(provider, r'[\s._\-]{0,2}')
        patterns.append({
            'key':      f'email_{provider}',
            'pattern':  f'(?i)({re.escape(provider)}|{obf})',
            'category': 'email', 'severity': 60, 'action': 'remove_message',
            'desc':     f'{provider.title()} email provider obfuscated',
        })
    return patterns


def build_phone_patterns() -> list[dict]:
    return [
        {
            'key':      'phone_international',
            'pattern':  r'(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{3,4}',
            'category': 'phone', 'severity': 65, 'action': 'remove_message',
            'desc':     'International phone number',
        },
        {
            'key':      'phone_spaced',
            'pattern':  r'(?i)(\d[\s.\-]*){8,15}',
            'category': 'phone', 'severity': 55, 'action': 'flag',
            'desc':     'Spaced / symbol-separated phone number',
        },
        {
            'key':      'phone_sharing_intent',
            'pattern':  r'(?i)(my\s*number|call\s*me|text\s*me|ring\s*me)\s*(is|at)?\s*:?\s*\+?[\d]',
            'category': 'phone', 'severity': 65, 'action': 'remove_message',
            'desc':     'Phone sharing intent',
        },
        {
            'key':      'phone_wa_number',
            'pattern':  r'(?i)(wa|whatsapp)[\s:]*\+?[\d][\d\s.\-]{6,}',
            'category': 'phone', 'severity': 75, 'action': 'remove_message',
            'desc':     'WhatsApp number sharing',
        },
    ]


def build_scam_patterns() -> list[dict]:
    return [
        {
            'key':      f'scam_{name.replace(" ", "_")}',
            'pattern':  f'(?i)({pat})',
            'category': 'scam', 'severity': severity, 'action': 'remove_message',
            'desc':     f'Scam phrase: {name}',
        }
        for name, pat, severity in SCAM_PHRASES
    ]


def build_harassment_patterns() -> list[dict]:
    return [
        {
            'key':      'harassment_threat',
            'pattern':  r'(?i)i\s*will\s*(kill|hurt|find|destroy|beat)\s*you',
            'category': 'harassment', 'severity': 95, 'action': 'remove_message',
            'desc':     'Physical threat',
        },
        {
            'key':      'harassment_bully',
            'pattern':  r'(?i)you\s*are\s*(stupid|idiot|moron|garbage|worthless|trash)',
            'category': 'harassment', 'severity': 70, 'action': 'remove_message',
            'desc':     'Bullying / abusive language',
        },
        {
            'key':      'harassment_intimidation',
            'pattern':  r'(?i)(watch\s*your\s*back|you\s*will\s*(regret|pay\s*for\s*this))',
            'category': 'harassment', 'severity': 80, 'action': 'remove_message',
            'desc':     'Intimidation',
        },
    ]


def build_spam_patterns() -> list[dict]:
    return [
        {
            'key':      'spam_excessive_caps',
            'pattern':  r'[A-Z]{15,}',
            'category': 'spam', 'severity': 25, 'action': 'flag',
            'desc':     'Excessive capitalization',
        },
        {
            'key':      'spam_repeated_chars',
            'pattern':  r'(.)\1{8,}',
            'category': 'spam', 'severity': 20, 'action': 'flag',
            'desc':     'Repeated characters',
        },
        {
            'key':      'spam_contact_solicitation',
            'pattern':  r'(?i)(contact|reach|message|dm|hit)\s*me\s*(at|on|via|through)\s*\w+',
            'category': 'spam', 'severity': 60, 'action': 'remove_message',
            'desc':     'Contact solicitation outside platform',
        },
    ]


# ── All pattern generation ───────────────────────────────────────────────────

def generate_all_patterns() -> list[dict]:
    all_patterns = []

    for platform in PLATFORMS:
        all_patterns.extend(build_platform_patterns(platform))

    all_patterns.extend(build_email_patterns())
    all_patterns.extend(build_phone_patterns())
    all_patterns.extend(build_scam_patterns())
    all_patterns.extend(build_harassment_patterns())
    all_patterns.extend(build_spam_patterns())

    # Deduplicate keys
    seen_keys: set[str] = set()
    unique = []
    for p in all_patterns:
        if p['key'] not in seen_keys:
            seen_keys.add(p['key'])
            unique.append(p)

    return unique


# ── Output formatters ────────────────────────────────────────────────────────

def to_sql(patterns: list[dict]) -> str:
    lines = [
        "-- AUTO-GENERATED by scripts/moderation/pattern_generator.py",
        "-- Do not edit manually. Re-run the generator to update.",
        "",
        "INSERT INTO moderation_rules (rule_key, category, pattern, pattern_type, severity, action, description, is_active, applies_to)",
        "VALUES"
    ]
    rows = []
    for p in patterns:
        desc     = p['desc'].replace("'", "''")
        pattern  = p['pattern'].replace("'", "''")
        category = p['category']
        key      = p['key']
        severity = p['severity']
        action   = p['action']
        rows.append(
            f"  ('{key}', '{category}', '{pattern}', 'regex', {severity}, "
            f"'{action}', '{desc}', true, ARRAY['message','listing','profile','review'])"
        )
    lines.append(",\n".join(rows))
    lines.append("ON CONFLICT (rule_key) DO UPDATE SET")
    lines.append("  pattern = EXCLUDED.pattern,")
    lines.append("  severity = EXCLUDED.severity,")
    lines.append("  action = EXCLUDED.action,")
    lines.append("  updated_at = timezone('utc', now());")
    return "\n".join(lines)


def to_kotlin(patterns: list[dict]) -> str:
    lines = [
        "// AUTO-GENERATED by scripts/moderation/pattern_generator.py",
        "// Do not edit manually.",
        "",
        "package com.example.moderation",
        "",
        "object GeneratedRules {",
        "    data class Rule(val key: String, val pattern: Regex, val category: String, val severity: Int, val action: String)",
        "",
        "    val RULES: List<Rule> = listOf(",
    ]
    for p in patterns:
        escaped = p['pattern'].replace('\\', '\\\\').replace('"', '\\"').replace('$', '\\$')
        lines.append(
            f'        Rule("{p["key"]}", Regex("{escaped}", RegexOption.IGNORE_CASE), '
            f'"{p["category"]}", {p["severity"]}, "{p["action"]}"),'
        )
    lines.append("    )")
    lines.append("}")
    return "\n".join(lines)


def to_json(patterns: list[dict]) -> str:
    return json.dumps(patterns, indent=2, ensure_ascii=False)


# ── Variant generator ────────────────────────────────────────────────────────

def generate_keyword_variants(keyword: str) -> list[str]:
    """Generate all plausible bypass variants for a keyword."""
    word = keyword.lower()
    variants = {keyword, word, word.upper(), word.capitalize()}

    # Separators
    for sep in [' ', '.', '-', '_', '*', '|', '+']:
        variants.add(sep.join(word))

    # Basic leet
    leet = word
    for k, v in {'a': '4', 'e': '3', 'i': '1', 'o': '0', 's': '5', 't': '7', 'g': '9'}.items():
        leet = leet.replace(k, v)
    variants.add(leet)

    # @ substitution
    variants.add(word.replace('a', '@'))
    variants.add(word.replace('o', '0'))

    return sorted(variants)


# ── CLI ──────────────────────────────────────────────────────────────────────

def main():
    parser = argparse.ArgumentParser(description='Sellora Moderation Pattern Generator')
    parser.add_argument('--output', choices=['sql', 'kotlin', 'json', 'summary'], default='summary')
    parser.add_argument('--file', type=str, help='Output file path')
    parser.add_argument('--variants-for', type=str, help='Generate variants for a keyword')
    args = parser.parse_args()

    if args.variants_for:
        variants = generate_keyword_variants(args.variants_for)
        print(f"\nVariants for '{args.variants_for}' ({len(variants)}):")
        for v in variants:
            print(f"  {v!r}")
        return

    patterns = generate_all_patterns()

    if args.output == 'sql':
        output = to_sql(patterns)
    elif args.output == 'kotlin':
        output = to_kotlin(patterns)
    elif args.output == 'json':
        output = to_json(patterns)
    else:
        # Summary
        from collections import Counter
        by_cat = Counter(p['category'] for p in patterns)
        print(f"\n✅  Generated {len(patterns)} patterns total")
        print(f"{'Category':<20} {'Count':>5}")
        print("─" * 28)
        for cat, count in sorted(by_cat.items()):
            print(f"{cat:<20} {count:>5}")
        print("\nUse --output sql|kotlin|json to export. Use --variants-for <word> to inspect bypasses.\n")
        return

    if args.file:
        with open(args.file, 'w', encoding='utf-8') as f:
            f.write(output)
        print(f"Wrote {len(patterns)} patterns to {args.file}")
    else:
        print(output)


if __name__ == '__main__':
    main()
