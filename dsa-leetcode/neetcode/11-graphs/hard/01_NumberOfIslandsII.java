/*
Problem 01: Number of Islands II  [Graphs | Hard]
LeetCode: 305 - https://leetcode.com/problems/number-of-islands-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an empty m x n grid of water cells. We perform a sequence of
addLand operations given by positions, where positions[i] = [ri, ci] turns the
water cell at (ri, ci) into land. After each operation, return the number of
islands. An island is a maximal group of land cells connected 4-directionally
(up/down/left/right). Surrounding water counts as separation. Return an array
answer where answer[i] is the island count after the i-th addLand.

Constraints: 1 <= m, n, positions.length <= ~10^4; 0 <= ri < m; 0 <= ci < n.
A position may repeat (adding land where land already exists is a no-op for count).

Example:
  Input:  m = 3, n = 3, positions = [[0,0],[0,1],[1,2],[2,1]]
  Output: [1, 1, 2, 3]
  After [0,0] -> 1 island. After [0,1] -> joins, still 1. After [1,2] -> new,
  2 islands. After [2,1] -> separate, 3 islands.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
After each addLand, mark the cell as land, then run a full BFS/DFS flood-fill
scan over the entire grid counting connected components from scratch. That is
O(m*n) per operation, giving O(k * m * n) total for k operations, which is far
too slow when both the grid and the operation count are large. Space is O(m*n)
for the grid plus the visited tracking each scan.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Union-Find (Disjoint Set Union) with path compression and union by rank.
Maintain a running island count. When a cell becomes land, increment count by 1,
then look at its 4 neighbors; for each neighbor that is already land and not yet
in the same set, union them and decrement count (two islands merged into one).
Handle duplicate positions by skipping already-land cells. Each operation is
near O(alpha(n)) amortized, giving O(k * alpha(m*n)) total.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class NumberOfIslandsII {
    private int[] parent; // DSU parent of each cell (flattened index)
    private int[] rank;    // union-by-rank tie-breaker

    private int find(int x) {
        // Path compression: point everything directly at the root.
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];
            x = parent[x];
        }
        return x;
    }

    public List<Integer> numIslands2(int m, int n, int[][] positions) {
        parent = new int[m * n];
        rank = new int[m * n];
        Arrays.fill(parent, -1); // -1 means "still water" (not yet land)

        boolean[] isLand = new boolean[m * n];
        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        List<Integer> answer = new ArrayList<>();
        int count = 0; // running number of islands

        for (int[] p : positions) {
            int r = p[0], c = p[1];
            int id = r * n + c; // flatten 2D coordinate to 1D index

            if (isLand[id]) { // duplicate addLand -> count unchanged
                answer.add(count);
                continue;
            }

            // Turn this water cell into a fresh single-cell island.
            isLand[id] = true;
            parent[id] = id;
            count++;

            // Try to merge with each already-land neighbor.
            for (int[] d : dirs) {
                int nr = r + d[0], nc = c + d[1];
                if (nr < 0 || nr >= m || nc < 0 || nc >= n) continue;
                int nid = nr * n + nc;
                if (!isLand[nid]) continue; // neighbor is water

                int ra = find(id), rb = find(nid);
                if (ra != rb) { // different islands -> merge, drop count
                    if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; }
                    parent[rb] = ra;
                    if (rank[ra] == rank[rb]) rank[ra]++;
                    count--;
                }
            }
            answer.add(count);
        }
        return answer;
    }

    public static void main(String[] args) {
        NumberOfIslandsII sol = new NumberOfIslandsII();
        int[][] positions = {{0, 0}, {0, 1}, {1, 2}, {2, 1}};
        System.out.println(sol.numIslands2(3, 3, positions)); // [1, 1, 2, 3]

        int[][] positions2 = {{0, 0}, {0, 0}, {1, 1}};
        System.out.println(sol.numIslands2(2, 2, positions2)); // [1, 1, 2]
    }
}

/* COMPLEXITY: Time O(k * alpha(m*n)) ~ O(k), Space O(m*n).
   TIPS/GOTCHAS: Increment count when adding land then decrement per successful
   union; guard against duplicate positions or you'll over-count. */
