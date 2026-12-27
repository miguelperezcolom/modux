# Required string inputs on portable HTTP services

A required string passes `NotBlank` when it contains at least one code point outside
Unicode's `White_Space` property. A missing value, JSON null, an empty string or a
string made entirely of the following characters returns HTTP 400 before the mapping
or custom hook runs.

| Code points | Characters |
| --- | --- |
| U+0009–U+000D | Tab, line feed, vertical tab, form feed, carriage return |
| U+0020, U+0085, U+00A0, U+1680 | Space, next line, no-break space, Ogham space mark |
| U+2000–U+200A | Spaces from en quad through hair space |
| U+2028, U+2029, U+202F, U+205F, U+3000 | Line and paragraph separators, narrow no-break space, medium mathematical space, ideographic space |

For example, `{"name":"\u00a0\u202f"}` is blank. The value in
`{"name":"\u00a0Ana\u202f"}` passes through unchanged, including both spaces.
Validation preserves the input. It never trims or normalizes a value.

Some invisible characters are valid input under this rule. Examples include
U+200B (zero-width space), U+FEFF and U+001C–U+001F. A product requiring visible
text needs its own domain check.

## Checking compatibility

Use the generated `openapi.json` for client validation. Its input pattern searches
for a single code point outside the table. Use a regex search because a full-string
match would reject multi-character names. The explicit ranges avoid the different
meanings of `\s` across validators. Output strings have no such restriction.

Run `python3 sample/portable/verify.py` from the repository root with the
[portable toolchains](README.md#repeat-the-live-checks) installed. The runner
checks each whitespace character individually and in combination. It also checks
that the services preserve nonblank input. Each case exercises the HTTP endpoint
and generated schema for both mapping and custom operations, before and after
regeneration.
