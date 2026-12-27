/*
Problem 29: Minimum Fuel Cost to Report to the Capital  [Graphs | Medium]
LeetCode: 2477 - https://leetcode.com/problems/minimum-fuel-cost-to-report-to-the-capital/

--- PROBLEM STATEMENT ---
There is a tree (n cities, nodes 0..n-1, with n-1 bidirectional roads). City 0 is the
capital. Each city has exactly one representative who must travel to the capital. roads[i] =
[a, b] is a road between a and b. Every car seats up to `seats` people and uses 1 liter of
fuel per road traveled. A representative may travel in their own car or share with others
along the route. Return the MINIMUM total liters of fuel to get all representatives to the
capital.
Constraints: 1 <= n <= 10^5, roads.length == n-1, 1 <= seats <= 10^5, tree is valid.

Example:
  Input: roads = [[0,1],[0,2],[0,3]], seats = 5
  Output: 3
  (Each of cities 1,2,3 drives one road to the capital: 1+1+1 = 3 liters.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate each representative individually: find the path from their city to the capital and
add its length, then somehow account for car-sharing by tracking how many people occupy each
road. Naively computing every path to the root is O(n) per city, O(n^2) total, and correctly
modeling sharing on top of that is fiddly. Space is O(n) for the tree. Far too slow for
n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Root the tree at the capital and DFS. Each subtree returns how many people (representatives)
it contains. When those `people` cross the single edge up to the parent, the number of cars
needed is ceil(people / seats), and each car burns 1 liter on that edge, so we add
ceil(people / seats) to the fuel total per edge. Summing this contribution over every edge as
we unwind the DFS gives the minimum fuel. This is O(n) time and space (one traversal).
*/

import java.util.ArrayList;
import java.util.List;

class MinimumFuelCostToReportToTheCapital {
    private List<List<Integer>> adj;
    private long fuel; // total liters
    private int seats;

    public long minimumFuelCost(int[][] roads, int seats) {
        int n = roads.length + 1;
        this.seats = seats;
        adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] r : roads) { adj.get(r[0]).add(r[1]); adj.get(r[1]).add(r[0]); }

        fuel = 0;
        dfs(0, -1); // root at the capital
        return fuel;
    }

    // returns the number of representatives in the subtree rooted at `node`
    private int dfs(int node, int parent) {
        int people = 1; // the representative living in this city
        for (int child : adj.get(node)) {
            if (child == parent) continue;
            int sub = dfs(child, node);          // people coming up from the child's subtree
            // those `sub` people cross the edge child->node: need ceil(sub/seats) cars, 1 L each
            fuel += (sub + seats - 1) / seats;   // integer ceiling division
            people += sub;
        }
        return people;
    }

    public static void main(String[] args) {
        MinimumFuelCostToReportToTheCapital sol = new MinimumFuelCostToReportToTheCapital();
        System.out.println(sol.minimumFuelCost(new int[][]{{0,1},{0,2},{0,3}}, 5));             // expected 3
        System.out.println(sol.minimumFuelCost(new int[][]{{3,1},{3,2},{1,0},{0,4},{0,5},{4,6}}, 2)); // expected 7
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Per edge, cars = ceil(people / seats). Use long for the total (n up to 1e5).
   Recursion depth can be ~n on a path-shaped tree; an explicit stack avoids stack overflow at scale. */
