/*
Problem 37: Time Needed to Inform All Employees  [Trees | Medium]
LeetCode: 1376 - https://leetcode.com/problems/time-needed-to-inform-all-employees/

--- PROBLEM STATEMENT ---
A company has n employees with a unique id 0..n-1. The head has id headID. Each employee
has one direct manager given by manager[i] (manager[headID] = -1). It takes informTime[i]
minutes for employee i to inform all of their direct subordinates (they all get informed
simultaneously). Return the number of minutes needed to inform ALL employees of an urgent
piece of news. The structure forms a tree rooted at headID.

Constraints:
- 1 <= n <= 10^5
- headID, manager[i] in valid ranges; manager[headID] == -1.
- informTime[i] == 0 if employee i has no subordinates.
- The given relations form a tree.

Example:
  Input:  n = 6, headID = 2, manager = [2,2,-1,2,2,2], informTime = [0,0,1,0,0,0]
  Output: 1
  (Head 2 informs everyone directly, taking 1 minute.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each employee, walk UP the manager chain to the head, summing the informTime of each
manager along the way to compute when that employee gets the news; the answer is the max
over all employees. Each upward walk can be O(n) in a skewed chain and we do it for all n
employees, giving O(n^2). It avoids building children lists but repeats work across
overlapping chains. Space is O(1) extra.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a children adjacency list from the manager array (manager[i] -> i), then traverse
DOWN from the head. The time for a subtree rooted at a manager is informTime[manager] plus
the maximum time of its subordinate subtrees; the overall answer is the time to reach the
deepest leaf along the costliest path. A DFS (or BFS with accumulated time) computes this
in a single pass: O(n) time, O(n) space for the adjacency list and recursion/queue.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

class TimeNeededToInformAllEmployees {

    public int numOfMinutes(int n, int headID, int[] manager, int[] informTime) {
        // Build children lists: for each i, manager[i] is its boss.
        List<List<Integer>> children = new ArrayList<>();
        for (int i = 0; i < n; i++) children.add(new ArrayList<>());
        for (int i = 0; i < n; i++) {
            if (manager[i] != -1) children.get(manager[i]).add(i);
        }
        // DFS from the head accumulating elapsed time.
        return dfs(headID, children, informTime);
    }

    // Returns the max time to inform every employee in the subtree rooted at 'id'.
    private int dfs(int id, List<List<Integer>> children, int[] informTime) {
        int maxSub = 0;
        // The deepest subordinate path determines this subtree's cost.
        for (int sub : children.get(id)) {
            maxSub = Math.max(maxSub, dfs(sub, children, informTime));
        }
        // This manager spends informTime[id] before any subordinate hears the news.
        return informTime[id] + maxSub;
    }

    // Iterative BFS alternative (avoids deep recursion on long chains) — shown for completeness.
    @SuppressWarnings("unused")
    private int numOfMinutesBFS(int n, int headID, int[] manager, int[] informTime) {
        List<List<Integer>> children = new ArrayList<>();
        for (int i = 0; i < n; i++) children.add(new ArrayList<>());
        for (int i = 0; i < n; i++) if (manager[i] != -1) children.get(manager[i]).add(i);

        int ans = 0;
        Deque<int[]> stack = new ArrayDeque<>(); // {employee, timeElapsedWhenInformed}
        stack.push(new int[]{headID, 0});
        while (!stack.isEmpty()) {
            int[] cur = stack.pop();
            int id = cur[0], t = cur[1];
            if (children.get(id).isEmpty()) ans = Math.max(ans, t); // a leaf finished
            for (int sub : children.get(id)) stack.push(new int[]{sub, t + informTime[id]});
        }
        return ans;
    }

    public static void main(String[] args) {
        TimeNeededToInformAllEmployees sol = new TimeNeededToInformAllEmployees();

        System.out.println(sol.numOfMinutes(
                6, 2, new int[]{2, 2, -1, 2, 2, 2}, new int[]{0, 0, 1, 0, 0, 0})); // 1

        System.out.println(sol.numOfMinutes(
                1, 0, new int[]{-1}, new int[]{0})); // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for adjacency + recursion/stack.
   TIPS/GOTCHAS: Build children from manager[] then go top-down. Answer is the MAX path cost,
   not a sum across siblings (subordinates are informed in parallel). Watch deep recursion;
   the iterative BFS variant is safer for n=10^5 skewed chains. */
