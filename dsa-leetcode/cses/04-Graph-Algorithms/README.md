# 04 — Graph Algorithms

> BFS and DFS through Dijkstra, Bellman-Ford, 0-1 BFS, topological DP, SCC, 2-SAT, Euler tours and max-flow. Recursion depth is a live hazard here; every file says how it is handled.

| # | Problem | Difficulty | Pattern |
|---|---|---|---|
| 01 | [Counting Rooms](01-1192-counting-rooms.md) | ★★☆☆☆ | Grid flood fill, count components |
| 02 | [Labyrinth](02-1193-labyrinth.md) | ★★★☆☆ | Grid BFS with path reconstruction |
| 03 | [Building Roads](03-1666-building-roads.md) | ★★☆☆☆ | Components, then bridge them |
| 04 | [Message Route](04-1667-message-route.md) | ★★☆☆☆ | BFS on a general graph, print path |
| 05 | [Building Teams](05-1668-building-teams.md) | ★★★☆☆ | Bipartite check by 2-colouring |
| 06 | [Round Trip](06-1669-round-trip.md) | ★★★★☆ | Undirected cycle via DFS back edge |
| 07 | [Monsters](07-1194-monsters.md) | ★★★★☆ | Multi-source BFS, then gated BFS |
| 08 | [Shortest Routes I](08-1671-shortest-routes-i.md) | ★★★★☆ | Dijkstra with a primitive heap |
| 09 | [Shortest Routes II](09-1672-shortest-routes-ii.md) | ★★★☆☆ | All-pairs shortest paths |
| 10 | [High Score](10-1673-high-score.md) | ★★★★☆ | Bellman-Ford, positive cycle |
| 11 | [Flight Discount](11-1195-flight-discount.md) | ★★★☆☆ | Layered-state Dijkstra |
| 12 | [Cycle Finding](12-1197-cycle-finding.md) | ★★★★☆ | Bellman-Ford negative cycle |
| 13 | [Flight Routes](13-1196-flight-routes.md) | ★★★★☆ | k-shortest paths, k-slot Dijkstra |
| 14 | [Round Trip II](14-1678-round-trip-ii.md) | ★★★☆☆ | Directed cycle via DFS colours |
| 15 | [Course Schedule](15-1679-course-schedule.md) | ★★☆☆☆ | Topological sort (Kahn peeling) |
| 16 | [Longest Flight Route](16-1680-longest-flight-route.md) | ★★★☆☆ | DAG longest path, topological DP |
| 17 | [Game Routes](17-1681-game-routes.md) | ★★★☆☆ | DAG path counting, topological DP |
| 18 | [Investigation](18-1202-investigation.md) | ★★★★☆ | Dijkstra carrying four DP values |
| 19 | [Planets Queries I](19-1750-planets-queries-i.md) | ★★★☆☆ | Binary lifting on a functional |
| 20 | [Planets Queries II](20-1160-planets-queries-ii.md) | ★★★★☆ | Functional graph decomposition |
| 21 | [Planets Cycles](21-1751-planets-cycles.md) | ★★★☆☆ | Functional graph, tail depth plus |
| 22 | [Road Reparation](22-1675-road-reparation.md) | ★★★☆☆ | Minimum spanning tree, Kruskal |
| 23 | [Road Construction](23-1676-road-construction.md) | ★★☆☆☆ | Incremental DSU with size stats |
| 24 | [Flight Routes Check](24-1682-flight-routes-check.md) | ★★★☆☆ | Strong connectivity by two BFS |
| 25 | [Planets and Kingdoms](25-1683-planets-and-kingdoms.md) | ★★★★☆ | Kosaraju SCC, two iterative passes |
| 26 | [Giant Pizza](26-1684-giant-pizza.md) | ★★★★★ | 2-SAT via implication graph + SCC |
| 27 | [Coin Collector](27-1686-coin-collector.md) | ★★★★☆ | SCC condensation + DAG longest path |
| 28 | [Mail Delivery](28-1691-mail-delivery.md) | ★★★★☆ | Hierholzer Eulerian circuit |
| 29 | [De Bruijn Sequence](29-1692-de-bruijn-sequence.md) | ★★★★★ | De Bruijn graph + Euler circuit |
| 30 | [Teleporters Path](30-1693-teleporters-path.md) | ★★★★☆ | Directed Eulerian path, Hierholzer |
| 31 | [Hamiltonian Flights](31-1690-hamiltonian-flights.md) | ★★★★☆ | Bitmask DP over subsets |
| 32 | [Knight's Tour](32-1689-knights-tour.md) | ★★★★☆ | Backtracking with Warnsdorff |
| 33 | [Download Speed](33-1694-download-speed.md) | ★★★★☆ | Maximum flow, Dinic's algorithm |
| 34 | [Police Chase](34-1695-police-chase.md) | ★★★★☆ | Minimum edge cut via max-flow |
| 35 | [School Dance](35-1696-school-dance.md) | ★★★★☆ | Maximum bipartite matching |
| 36 | [Distinct Routes](36-1711-distinct-routes.md) | ★★★★★ | Max-flow + flow decomposition |

---

← [All sections](../README.md) · [Java Toolkit](../00-Java-Toolkit.md)
→ Next: [Range Queries](../05-Range-Queries/README.md)
