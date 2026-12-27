# Advanced Hard Patterns

← [DSA & Algorithms](../README.md)

4 deep-dive pattern guides for L6+/Staff interviews and competitive programming.

| # | Pattern | Use When |
| :---: | :--- | :--- |
| 01 | [Segment Trees & Lazy Propagation](01-Segment-Trees-and-Lazy-Propagation.md) | Range aggregates + range updates, dynamic sparse coordinates (up to 10^9) |
| 02 | [Heavy-Light Decomposition (HLD)](02-Heavy-Light-Decomposition.md) | Dynamic path & subtree queries/updates on trees |
| 03 | [Digit DP & Bitmask SOS DP](03-Digit-DP-and-Bitmask-SOS.md) | Counting integers in [L, R] by digit constraints; subset/submask sums in O(N * 2^N) |
| 04 | [Aho-Corasick & Suffix Automaton](04-Aho-Corasick-and-Suffix-Automaton.md) | Multi-pattern streaming search; linear-time substring & LCS queries |

## Complexity Summary

| Pattern | Build | Query | Update | Space |
| :--- | :--- | :--- | :--- | :--- |
| Lazy Segment Tree | `O(N)` | `O(log N)` | `O(log N)` | `O(N)` |
| Dynamic Segment Tree | `O(1)` | `O(log C)` | `O(log C)` | `O(Q log C)` |
| Heavy-Light Decomposition | `O(N)` | `O(log^2 N)` path | `O(log^2 N)` path | `O(N)` |
| Digit DP | `O(1)` | `O(D * S * B)` | — | `O(D * S)` |
| SOS DP | — | `O(1)` | `O(N * 2^N)` total | `O(2^N)` |
| Aho-Corasick | `O(sum(|P|) * |Σ|)` | `O(|T| + matches)` | — | `O(sum(|P|) * |Σ|)` |
| Suffix Automaton | `O(|S| * |Σ|)` | `O(|P|)` | `O(1)` amortized | `O(|S| * |Σ|)` |
