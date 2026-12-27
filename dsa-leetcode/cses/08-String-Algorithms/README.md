# 08 — String Algorithms

> Beyond LeetCode Hard. Z-function, KMP, double hashing, Manacher, suffix arrays with Kasai LCP, suffix automata and Aho-Corasick, each with a real implementation rather than a sketch.

| # | Problem | Difficulty | Pattern |
|---|---|---|---|
| 01 | [Word Combinations](01-1731-word-combinations.md) | ★★★★☆ | Trie walk + prefix DP |
| 02 | [String Matching](02-1753-string-matching.md) | ★★★★☆ | KMP failure function |
| 03 | [Finding Borders](03-1732-finding-borders.md) | ★★★☆☆ | KMP failure-link chain |
| 04 | [Finding Periods](04-1733-finding-periods.md) | ★★★☆☆ | Border-period duality via KMP |
| 05 | [Minimal Rotation](05-1110-minimal-rotation.md) | ★★★★☆ | Two-pointer least-rotation scan |
| 06 | [Longest Palindrome](06-1111-longest-palindrome.md) | ★★★★☆ | Manacher palindrome radii |
| 07 | [All Palindromes](07-3138-all-palindromes.md) | ★★★★☆ | Manacher radii swept by end index |
| 08 | [Required Substring](08-1112-required-substring.md) | ★★★★★ | KMP automaton DP, counted by |
| 09 | [Palindrome Queries](09-2420-palindrome-queries.md) | ★★★★★ | Polynomial hash inside a Fenwick |
| 10 | [Finding Patterns](10-2102-finding-patterns.md) | ★★★★★ | Suffix automaton, substring |
| 11 | [Counting Patterns](11-2103-counting-patterns.md) | ★★★★★ | Suffix automaton, endpos sizes up |
| 12 | [Pattern Positions](12-2104-pattern-positions.md) | ★★★★★ | Suffix automaton, first endpos |
| 13 | [Distinct Substrings](13-2105-distinct-substrings.md) | ★★★★★ | Suffix array + LCP subtraction |
| 14 | [Distinct Subsequences](14-1149-distinct-subsequences.md) | ★★★★☆ | Doubling DP minus last occurrence |
| 15 | [Repeating Substring](15-2106-repeating-substring.md) | ★★★★☆ | Binary search + double hashing |
| 16 | [String Functions](16-2107-string-functions.md) | ★★★★☆ | Z-function and KMP failure links |
| 17 | [Inverse Suffix Array](17-3225-inverse-suffix-array.md) | ★★★★☆ | Greedy Ψ-descent over suffix ranks |
| 18 | [String Transform](18-1113-string-transform.md) | ★★★★☆ | Inverse Burrows-Wheeler, LF-mapping |
| 19 | [Substring Order I](19-2108-substring-order-i.md) | ★★★★☆ | Suffix array + LCP, rank-k walk |
| 20 | [Substring Order II](20-2109-substring-order-ii.md) | ★★★★★ | Suffix automaton + occurrence DP |
| 21 | [Substring Distribution](21-2110-substring-distribution.md) | ★★★★☆ | LCP array + difference array |

---

← [All sections](../README.md) · [Java Toolkit](../00-Java-Toolkit.md)
→ Next: [Geometry](../09-Geometry/README.md)
