/*
Problem 33: Number of Provinces  [Graphs | Medium]
LeetCode: 547 - https://leetcode.com/problems/number-of-provinces/

--- PROBLEM STATEMENT ---
There are n cities. Some are directly connected. A province is a group of
directly or indirectly connected cities; no city outside the group is connected
to any city inside. You're given an n x n matrix isConnected where
isConnected[i][j] = 1 if city i and city j are directly connected, else 0.
Return the total number of provinces.

Constraints:
- 1 <= n <= 200
- isConnected[i][i] == 1, isConnected[i][j] == isConnected[j][i] (symmetric).

Example:
Input: isConnected = {{1,1,0},
                      {1,1,0},
                      {0,0,1}}
Output: 2
(Cities 0 and 1 form one province; city 2 is its own.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This is just counting connected components in an undirected graph given as an
adjacency matrix. The straightforward approach is to iterate every city, and for
each unvisited city run a DFS/BFS over the matrix marking the whole component
visited, incrementing a counter once per launch. Scanning the matrix is O(n^2)
and DFS over it is also O(n^2), so the total is O(n^2). Space is O(n) for the
visited array plus recursion.

--- OPTIMAL (how I'd explain it in an interview) ---
Union-Find (Disjoint Set Union) is the cleanest fit: start with n separate sets,
then for each pair (i,j) with isConnected[i][j]==1, union them. The number of
remaining distinct roots is the number of provinces. With path compression and
union by rank, the operations are near-constant amortized, so the cost is
dominated by the O(n^2) scan of the matrix. Space is O(n). DFS counting is
equally valid and same complexity; I'll show DSU since it generalizes to streams.
*/

class NumberOfProvinces {

    private int[] parent, rank;

    private int find(int x) {
        // Path compression: flatten the tree as we look up the root.
        if (parent[x] != x) parent[x] = find(parent[x]);
        return parent[x];
    }

    private void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra == rb) return;             // already same set
        if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; } // attach smaller under larger
        parent[rb] = ra;
        if (rank[ra] == rank[rb]) rank[ra]++;
    }

    public int findCircleNum(int[][] isConnected) {
        int n = isConnected.length;
        parent = new int[n];
        rank = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i; // each city its own set

        // Union every directly connected pair (upper triangle is enough).
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++)
                if (isConnected[i][j] == 1) union(i, j);

        // Count distinct roots = number of provinces.
        int provinces = 0;
        for (int i = 0; i < n; i++)
            if (find(i) == i) provinces++;
        return provinces;
    }

    public static void main(String[] args) {
        NumberOfProvinces s = new NumberOfProvinces();
        int[][] a = {{1,1,0},{1,1,0},{0,0,1}};
        System.out.println("Provinces: " + s.findCircleNum(a)); // 2

        NumberOfProvinces s2 = new NumberOfProvinces();
        int[][] b = {{1,0,0},{0,1,0},{0,0,1}};
        System.out.println("Provinces: " + s2.findCircleNum(b)); // 3
    }
}

/* COMPLEXITY: Time O(n^2 * alpha(n)) ~ O(n^2), Space O(n).
   TIPS/GOTCHAS: The matrix is symmetric, so only scan j>i to halve work.
   Always reset parent/rank per instance (here done in findCircleNum). */
