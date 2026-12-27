/*
Problem 07: Find the City With the Smallest Number of Neighbors at a Threshold Distance  [Advanced Graphs | Medium]
LeetCode: 1334 - https://leetcode.com/problems/find-the-city-with-the-smallest-number-of-neighbors-at-a-threshold-distance/

--- PROBLEM STATEMENT ---
There are n cities (0..n-1) connected by bidirectional weighted edges
edges[i] = [from, to, weight]. Given an integer distanceThreshold, find the city
with the SMALLEST number of other cities reachable within total path distance
<= distanceThreshold. If multiple cities tie, return the one with the GREATEST
index number.
Constraints: 2 <= n <= 100; 1 <= edges.length <= n*(n-1)/2; edges distinct,
no self loops; 1 <= weight, distanceThreshold <= 10^4.
Example:
  Input: n=4, edges=[[0,1,3],[1,2,1],[1,3,4],[2,3,1]], distanceThreshold=4
  Output: 3  (city 3 reaches only {1,2}; city 0 reaches {1,2}; tie -> greatest index 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Run Dijkstra (or BFS-relax) once from each of the n cities to get all shortest
distances, then for each city count how many others are within the threshold.
n single-source runs cost O(n * E log n). Perfectly fine for n=100, but more code
than necessary given the small dense bound.

--- OPTIMAL (how I'd explain it in an interview) ---
n is tiny (<= 100), so all-pairs shortest paths via Floyd-Warshall is the cleanest
fit: a dist[i][j] matrix initialized with edges and INF, then the triple loop that
relaxes dist[i][j] via every intermediate k. Afterwards, for each city count
reachable neighbors within the threshold and pick the city with the fewest, breaking
ties toward the larger index by iterating and using <= when comparing counts.
Complexity O(n^3) which is ~10^6 here.
*/

class FindTheCityWithTheSmallestNumberOfNeighborsAtAThresholdDistance {

    public int findTheCity(int n, int[][] edges, int distanceThreshold) {
        final int INF = 1_000_000_000;
        int[][] dist = new int[n][n];
        for (int[] row : dist) java.util.Arrays.fill(row, INF);
        for (int i = 0; i < n; i++) dist[i][i] = 0;

        // Undirected edges -> fill both directions.
        for (int[] e : edges) {
            dist[e[0]][e[1]] = e[2];
            dist[e[1]][e[0]] = e[2];
        }

        // Floyd-Warshall: allow each k as an intermediate node.
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                if (dist[i][k] == INF) continue; // pruning: no path i->k
                for (int j = 0; j < n; j++) {
                    if (dist[i][k] + dist[k][j] < dist[i][j]) {
                        dist[i][j] = dist[i][k] + dist[k][j];
                    }
                }
            }
        }

        // Pick city with fewest reachable neighbors; ties -> greatest index.
        int bestCity = -1, bestCount = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            int count = 0;
            for (int j = 0; j < n; j++) {
                if (i != j && dist[i][j] <= distanceThreshold) count++;
            }
            // <= ensures a later (greater) index wins ties.
            if (count <= bestCount) {
                bestCount = count;
                bestCity = i;
            }
        }
        return bestCity;
    }

    public static void main(String[] args) {
        FindTheCityWithTheSmallestNumberOfNeighborsAtAThresholdDistance sol =
                new FindTheCityWithTheSmallestNumberOfNeighborsAtAThresholdDistance();
        System.out.println(sol.findTheCity(4,
                new int[][]{{0, 1, 3}, {1, 2, 1}, {1, 3, 4}, {2, 3, 1}}, 4)); // 3
        System.out.println(sol.findTheCity(5,
                new int[][]{{0, 1, 2}, {0, 4, 8}, {1, 2, 3}, {1, 4, 2}, {2, 3, 1}, {3, 4, 1}}, 2)); // 0
    }
}

/* COMPLEXITY: Time O(n^3), Space O(n^2).
   TIPS/GOTCHAS: Small n -> Floyd-Warshall. Edges are undirected. Tie-break to the
   GREATEST index: iterate ascending and use <= when comparing counts. */
