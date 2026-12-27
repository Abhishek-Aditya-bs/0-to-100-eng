/*
Problem 08: Minimum Cost to Convert String I  [Advanced Graphs | Medium]
LeetCode: 2976 - https://leetcode.com/problems/minimum-cost-to-convert-string-i/

--- PROBLEM STATEMENT ---
Given two 0-indexed strings source and target of equal length n (lowercase
letters), plus arrays original, changed, and cost where cost[i] is the cost of
changing character original[i] into changed[i]. Starting from source, in one
operation you may change a character x to y at cost z if some j has original[j]==x,
changed[j]==y, cost[j]==z. Return the minimum total cost to convert source into
target, or -1 if impossible. (Multiple (original,changed) pairs may repeat with
different costs; use the cheapest.)
Constraints: 1 <= source.length == target.length <= 10^5;
1 <= cost.length == original.length == changed.length <= 2000;
all chars lowercase; 1 <= cost[i] <= 10^6; original[i] != changed[i].
Example:
  Input: source="abcd", target="acbe",
         original=["a","b","c","c","e","d"], changed=["b","c","b","e","b","e"],
         cost=[2,5,5,1,2,20]
  Output: 28

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each differing position, run a fresh Dijkstra over the 26-letter conversion
graph to find the cheapest way to turn source[i] into target[i], then sum. With n
up to 10^5 positions and a Dijkstra each time this repeats the same shortest-path
work over and over and is wasteful, even though the per-run graph is tiny.

--- OPTIMAL (how I'd explain it in an interview) ---
There are only 26 letters, so model letters as nodes and conversions as directed
weighted edges, keeping the minimum cost on duplicate edges. Run Floyd-Warshall
ONCE to get the all-pairs minimum conversion cost between every pair of letters
(O(26^3)). Then scan source vs target: for each position add dist[source[i]][target[i]];
if any required conversion is infinite (impossible), return -1. This separates the
one-time APSP precompute from a single O(n) pass.
*/

class MinimumCostToConvertStringI {

    public long minimumCost(String source, String target, char[] original, char[] changed, int[] cost) {
        final long INF = Long.MAX_VALUE / 4;
        long[][] dist = new long[26][26];
        for (long[] row : dist) java.util.Arrays.fill(row, INF);
        for (int i = 0; i < 26; i++) dist[i][i] = 0;

        // Build the 26-node conversion graph, keeping the cheapest parallel edge.
        for (int i = 0; i < cost.length; i++) {
            int u = original[i] - 'a', v = changed[i] - 'a';
            dist[u][v] = Math.min(dist[u][v], cost[i]);
        }

        // Floyd-Warshall over 26 letters -> all-pairs cheapest conversion cost.
        for (int k = 0; k < 26; k++) {
            for (int i = 0; i < 26; i++) {
                if (dist[i][k] == INF) continue;
                for (int j = 0; j < 26; j++) {
                    if (dist[i][k] + dist[k][j] < dist[i][j]) {
                        dist[i][j] = dist[i][k] + dist[k][j];
                    }
                }
            }
        }

        // Sum the cheapest conversion at each position; impossible -> -1.
        long total = 0;
        for (int i = 0; i < source.length(); i++) {
            int s = source.charAt(i) - 'a', t = target.charAt(i) - 'a';
            if (s == t) continue;
            if (dist[s][t] >= INF) return -1; // no conversion path s -> t
            total += dist[s][t];
        }
        return total;
    }

    public static void main(String[] args) {
        MinimumCostToConvertStringI sol = new MinimumCostToConvertStringI();
        System.out.println(sol.minimumCost("abcd", "acbe",
                new char[]{'a', 'b', 'c', 'c', 'e', 'd'},
                new char[]{'b', 'c', 'b', 'e', 'b', 'e'},
                new int[]{2, 5, 5, 1, 2, 20})); // 28
        System.out.println(sol.minimumCost("aaaa", "bbbb",
                new char[]{'a', 'c'}, new char[]{'c', 'b'}, new int[]{1, 2})); // 12
    }
}

/* COMPLEXITY: Time O(26^3 + m + n), Space O(26^2).
   TIPS/GOTCHAS: Only 26 letters -> one Floyd-Warshall, not per-position Dijkstra.
   Keep MIN cost on duplicate edges. Use long: total can exceed int (10^5 * 10^6). */
