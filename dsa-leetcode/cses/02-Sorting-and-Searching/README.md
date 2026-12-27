# 02 — Sorting and Searching

> The highest-yield section in the whole set for interviews. Two pointers, sweep line, binary search on the answer, prefix sums with a hash map, and greedy with a real exchange-argument proof.

| # | Problem | Difficulty | Pattern |
|---|---|---|---|
| 01 | [Distinct Numbers](01-1621-distinct-numbers.md) | ★★☆☆☆ | Sort, then scan adjacent pairs |
| 02 | [Apartments](02-1084-apartments.md) | ★★★☆☆ | Sort both, two pointers, greedy |
| 03 | [Ferris Wheel](03-1090-ferris-wheel.md) | ★★★☆☆ | Sort, lightest-with-heaviest greedy |
| 04 | [Concert Tickets](04-1091-concert-tickets.md) | ★★★☆☆ | Multiset predecessor query |
| 05 | [Restaurant Customers](05-1619-restaurant-customers.md) | ★★★☆☆ | Sweep line over +1/−1 events |
| 06 | [Movie Festival](06-1629-movie-festival.md) | ★★★☆☆ | Interval scheduling, earliest end |
| 07 | [Sum of Two Values](07-1640-sum-of-two-values.md) | ★★☆☆☆ | Sorted two pointers / complement |
| 08 | [Maximum Subarray Sum](08-1643-maximum-subarray-sum.md) | ★★☆☆☆ | Kadane / prefix-min scan |
| 09 | [Stick Lengths](09-1074-stick-lengths.md) | ★★☆☆☆ | Sort, then median minimises L1 |
| 10 | [Missing Coin Sum](10-2183-missing-coin-sum.md) | ★★★☆☆ | Sort + greedy reachability |
| 11 | [Collecting Numbers](11-2216-collecting-numbers.md) | ★★☆☆☆ | Invert to a position array |
| 12 | [Collecting Numbers II](12-2217-collecting-numbers-ii.md) | ★★★☆☆ | Delta update of a counted invariant |
| 13 | [Playlist](13-1141-playlist.md) | ★★★☆☆ | Sliding window, last-seen index |
| 14 | [Towers](14-1073-towers.md) | ★★★★☆ | Greedy on a multiset of tops |
| 15 | [Traffic Lights](15-1163-traffic-lights.md) | ★★★☆☆ | Offline reversal, gap merging |
| 16 | [Distinct Values Subarrays](16-3420-distinct-values-subarrays.md) | ★★☆☆☆ | Two pointers, count per right end |
| 17 | [Distinct Values Subsequences](17-3421-distinct-values-subsequences.md) | ★★☆☆☆ | Multiplication principle on multiplicities |
| 18 | [Josephus Problem I](18-2162-josephus-problem-i.md) | ★★☆☆☆ | Queue simulation, rotate and drop |
| 19 | [Josephus Problem II](19-2163-josephus-problem-ii.md) | ★★★★☆ | Fenwick tree as order statistic |
| 20 | [Nested Ranges Check](20-2168-nested-ranges-check.md) | ★★★☆☆ | Sort by start, sweep one extreme |
| 21 | [Nested Ranges Count](21-2169-nested-ranges-count.md) | ★★★★☆ | Sort, then Fenwick over ends |
| 22 | [Room Allocation](22-1164-room-allocation.md) | ★★★☆☆ | Sweep by arrival, reuse pool |
| 23 | [Factory Machines](23-1620-factory-machines.md) | ★★★☆☆ | Binary search on the answer |
| 24 | [Tasks and Deadlines](24-1630-tasks-and-deadlines.md) | ★★☆☆☆ | Greedy, shortest job first |
| 25 | [Reading Books](25-1631-reading-books.md) | ★★★☆☆ | Lower bounds: sum vs 2 |
| 26 | [Sum of Three Values](26-1641-sum-of-three-values.md) | ★★★☆☆ | Sort, fix one, two pointers |
| 27 | [Sum of Four Values](27-1642-sum-of-four-values.md) | ★★★☆☆ | Hash every pair sum, meet in middle |
| 28 | [Nearest Smaller Values](28-1645-nearest-smaller-values.md) | ★★★☆☆ | Monotonic stack, previous smaller |
| 29 | [Subarray Sums I](29-1660-subarray-sums-i.md) | ★★☆☆☆ | Two-pointer window, positive values |
| 30 | [Subarray Sums II](30-1661-subarray-sums-ii.md) | ★★★☆☆ | Prefix sum + hash map counting |
| 31 | [Subarray Divisibility](31-1662-subarray-divisibility.md) | ★★★☆☆ | Prefix sum modulo, bucket count |
| 32 | [Distinct Values Subarrays II](32-2428-distinct-values-subarrays-ii.md) | ★★★☆☆ | Sliding window, count at-most-k |
| 33 | [Array Division](33-1085-array-division.md) | ★★★☆☆ | Binary search on the answer |
| 34 | [Movie Festival II](34-1632-movie-festival-ii.md) | ★★★★☆ | Interval greedy + TreeMap best fit |
| 35 | [Maximum Subarray Sum II](35-1644-maximum-subarray-sum-ii.md) | ★★★★☆ | Prefix sums + monotonic deque min |

---

← [All sections](../README.md) · [Java Toolkit](../00-Java-Toolkit.md)
→ Next: [Dynamic Programming](../03-Dynamic-Programming/README.md)
