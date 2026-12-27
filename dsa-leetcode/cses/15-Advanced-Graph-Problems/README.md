# 15 — Advanced Graph Problems

> Problems that compose two ideas rather than applying one: Kruskal plus small-to-large, SCC condensation plus DAG DP, block-cut trees, binary lifting on a Kruskal reconstruction tree.

| # | Problem | Difficulty | Pattern |
|---|---|---|---|
| 01 | [Nearest Shops](01-3303-nearest-shops.md) | ★★★★☆ | Multi-source BFS + top-2 labels |
| 02 | [Prüfer Code](02-1134-prufer-code.md) | ★★★★☆ | Prüfer decode + monotone leaf pointer |
| 03 | [Tree Traversals](03-1702-tree-traversals.md) | ★★★☆☆ | Preorder/inorder split + index map |
| 04 | [Course Schedule II](04-1757-course-schedule-ii.md) | ★★★★★ | Reverse-graph Kahn + largest sink last |
| 05 | [Acyclic Graph Edges](05-1756-acyclic-graph-edges.md) | ★★☆☆☆ | Orient every edge low → high |
| 06 | [Strongly Connected Edges](06-2177-strongly-connected-edges.md) | ★★★★★ | Robbins' theorem: DFS orientation + bridges |
| 07 | [Even Outdegree Edges](07-2179-even-outdegree-edges.md) | ★★★★☆ | DFS tree + bottom-up parity fix |
| 08 | [Graph Girth](08-1707-graph-girth.md) | ★★★☆☆ | BFS from every node, non-tree edge |
| 09 | [Fixed Length Walk Queries](09-3357-fixed-length-walk-queries.md) | ★★★★☆ | parity-doubled BFS, offline by source |
| 10 | [Transfer Speeds Sum](10-3111-transfer-speeds-sum.md) | ★★★★☆ | descending Kruskal sweep + DSU sizes |
| 11 | [MST Edge Check](11-3407-mst-edge-check.md) | ★★★★☆ | Kruskal by weight class + cut property |
| 12 | [MST Edge Set Check](12-3408-mst-edge-set-check.md) | ★★★★★ | weight-class contraction + query DSU |
| 13 | [MST Edge Cost](13-3409-mst-edge-cost.md) | ★★★★☆ | Kruskal + path-max binary lifting |
| 14 | [Network Breakdown](14-1677-network-breakdown.md) | ★★★☆☆ | Offline reverse-time union-find |
| 15 | [Tree Coin Collecting I](15-3114-tree-coin-collecting-i.md) | ★★★★☆ | Multi-source BFS + path-min lifting |
| 16 | [Tree Coin Collecting II](16-3149-tree-coin-collecting-ii.md) | ★★★★★ | Steiner core + projection + LCA |
| 17 | [Tree Isomorphism I](17-1700-tree-isomorphism-i.md) | ★★★★☆ | AHU canonical form, interned ids |
| 18 | [Tree Isomorphism II](18-1701-tree-isomorphism-ii.md) | ★★★★★ | Centroid rooting + AHU canonical form |
| 19 | [Flight Route Requests](19-1699-flight-route-requests.md) | ★★★★★ | DSU weak components + directed cycle test |
| 20 | [Critical Cities](20-1703-critical-cities.md) | ★★★★★ | s-t dominators by interval sweep |
| 21 | [Visiting Cities](21-1203-visiting-cities.md) | ★★★★☆ | shortest-path DAG + cover sweep |
| 22 | [Graph Coloring](22-3308-graph-coloring.md) | ★★★★☆ | chromatic number by submask DP |
| 23 | [Bus Companies](23-3158-bus-companies.md) | ★★★☆☆ | hyperedges as virtual nodes + Dijkstra |
| 24 | [Split into Two Paths](24-3358-split-into-two-paths.md) | ★★★★★ | Topological order + two-tail DP |
| 25 | [Network Renovation](25-1704-network-renovation.md) | ★★★★☆ | Bridge tree + leaf pairing |
| 26 | [Forbidden Cities](26-1705-forbidden-cities.md) | ★★★★★ | Block-cut tree + LCA path test |
| 27 | [Creating Offices](27-1752-creating-offices.md) | ★★★★★ | Deepest-first greedy + centroid |
| 28 | [New Flight Routes](28-1685-new-flight-routes.md) | ★★★★★ | SCC condensation + source-sink |

---

← [All sections](../README.md) · [Java Toolkit](../00-Java-Toolkit.md)
→ Next: [Counting Problems](../16-Counting-Problems/README.md)
