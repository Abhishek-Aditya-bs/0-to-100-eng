# 10 — Advanced Techniques

> The hardest section in the set. Meet in the middle, word-parallel long[] bitsets, treaps, bridges and articulation points, divide-and-conquer DP, Knuth optimisation, convex hull trick, FFT/NTT, offline dynamic connectivity, min-cost max-flow.

| # | Problem | Difficulty | Pattern |
|---|---|---|---|
| 01 | [Meet in the Middle](01-1628-meet-in-the-middle.md) | ★★★★☆ | Split the exponent in half |
| 02 | [Hamming Distance](02-2136-hamming-distance.md) | ★★★☆☆ | Pack bits, XOR, popcount |
| 03 | [Corner Subgrid Check](03-3360-corner-subgrid-check.md) | ★★★★☆ | Column-pair pigeonhole per letter |
| 04 | [Corner Subgrid Count](04-2137-corner-subgrid-count.md) | ★★★★☆ | Row-pair AND with a `long[]` bitset |
| 05 | [Reachable Nodes](05-2138-reachable-nodes.md) | ★★★★☆ | Bitset DP over reverse topo order |
| 06 | [Reachability Queries](06-2143-reachability-queries.md) | ★★★★★ | SCC condensation + blocked bitsets |
| 07 | [Cut and Paste](07-2072-cut-and-paste.md) | ★★★★★ | Implicit treap: split and merge |
| 08 | [Substring Reversals](08-2073-substring-reversals.md) | ★★★★★ | Implicit treap, lazy reversal |
| 09 | [Reversals and Sums](09-2074-reversals-and-sums.md) | ★★★★★ | Implicit treap with a subtree aggregate |
| 10 | [Necessary Roads](10-2076-necessary-roads.md) | ★★★★☆ | Tarjan bridges via DFS low-link |
| 11 | [Necessary Cities](11-2077-necessary-cities.md) | ★★★★☆ | Articulation points via DFS low-link |
| 12 | [Eulerian Subgraphs](12-2078-eulerian-subgraphs.md) | ★★★★★ | Cycle space dimension over GF(2) |
| 13 | [Monster Game I](13-2084-monster-game-i.md) | ★★★★☆ | DP + monotone convex hull trick |
| 14 | [Monster Game II](14-2085-monster-game-ii.md) | ★★★★★ | Li Chao tree (dynamic CHT) |
| 15 | [Subarray Squares](15-2086-subarray-squares.md) | ★★★★☆ | divide-and-conquer DP optimisation |
| 16 | [Houses and Schools](16-2087-houses-and-schools.md) | ★★★★★ | weighted median + D&C DP optimisation |
| 17 | [Knuth Division](17-2088-knuth-division.md) | ★★★★★ | interval DP + Knuth optimisation |
| 18 | [Apples and Bananas](18-2111-apples-and-bananas.md) | ★★★★★ | FFT polynomial convolution |
| 19 | [One Bit Positions](19-2112-one-bit-positions.md) | ★★★★★ | autocorrelation by NTT |
| 20 | [Signal Processing](20-2113-signal-processing.md) | ★★★★★ | Cross-correlation via NTT |
| 21 | [New Roads Queries](21-2101-new-roads-queries.md) | ★★★★☆ | Kruskal reconstruction tree + LCA |
| 22 | [Dynamic Connectivity](22-2133-dynamic-connectivity.md) | ★★★★★ | Segment tree on time + DSU rollback |
| 23 | [Parcel Delivery](23-2121-parcel-delivery.md) | ★★★★☆ | Min-cost max-flow, SSP + potentials |
| 24 | [Task Assignment](24-2129-task-assignment.md) | ★★★★☆ | Assignment problem via min-cost flow |
| 25 | [Distinct Routes II](25-2130-distinct-routes-ii.md) | ★★★★★ | Min-cost k edge-disjoint paths |

---

← [All sections](../README.md) · [Java Toolkit](../00-Java-Toolkit.md)
→ Next: [Sliding Window Problems](../11-Sliding-Window-Problems/README.md)
