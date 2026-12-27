/*
Problem 44: Most Profitable Path in a Tree  [Graphs | Medium]
LeetCode: 2467 - https://leetcode.com/problems/most-profitable-path-in-a-tree/

--- PROBLEM STATEMENT ---
There is an undirected tree with n nodes (0..n-1) rooted at node 0, given by edges[i] = [ai, bi].
Each node i has a gate with a cost/reward amount[i] (can be negative = cost, positive = reward).
At the same time:
  - Alice starts at node 0 and walks toward some leaf (her choice).
  - Bob starts at node "bob" and walks toward node 0 (fixed path, one step per second).
Both move ONE edge per second. Opening a gate's reward/cost is collected when you arrive:
  - If Alice reaches a gate first, she gets the full amount[i].
  - If they arrive at the same gate at the same time, they SPLIT it: each gets amount[i]/2.
  - If Bob reaches a gate before Alice, the gate is already open so Alice gets 0 for it; Bob's
    own gains/losses do NOT count toward the answer.
Alice always reaches a LEAF (her chosen path ends at a leaf). Return the maximum NET income Alice
can have over all her leaf-path choices.
Constraints: 2 <= n <= 10^5; -10^4 <= amount[i] <= 10^4; amount[i] is even.

Example:
Input: edges = [[0,1],[1,2],[1,3],[3,4]], bob = 3, amount = [-2,4,2,-4,6]
Output: 6
Explanation: Alice's best leaf path is 0 -> 1 -> 3 -> 4. Bob's path to 0 is 3 -> 1 -> 0.
  t0: Alice at 0 (-2), Bob at 3.  t1: Alice at 1 (+4), Bob at 1 -> meet, split 4 => +2 each.
  t2: Alice at 3, but Bob already opened 3 at t0 => Alice gets 0.  t3: Alice at 4 (+6).
  Net = -2 + (4/2) + 0 + 6 = 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every root-to-leaf path Alice could take. For each, simulate Bob's fixed path to the
root and compute, gate by gate, who arrives first using each node's depth/time. Summing over all
leaf paths and recomputing Bob's timing each time is wasteful and can blow up. Conceptually it
is correct but redundant; in the worst case it is far more than linear work.

--- OPTIMAL (how I'd explain it in an interview) ---
Two phases. PHASE 1: find Bob's arrival TIME at each node on his path to the root. Bob's route is
unique (it's a tree), so DFS/BFS from node 0 to record each node's parent and depth, then walk
from bob up to root assigning bobTime[node] = step index; nodes off Bob's path get +infinity.
PHASE 2: a single DFS from root with Alice's time = depth. At each node compare Alice's time to
bobTime: if Alice earlier she takes full amount, if equal they split, if Bob earlier she takes 0.
Carry the running income down; at every leaf record the max. O(n) time and space.
*/

import java.util.ArrayList;
import java.util.List;

class MostProfitablePathInATree {

    private List<List<Integer>> adj;
    private int[] amount;
    private int[] bobTime;     // time Bob reaches each node (Integer.MAX_VALUE if never)
    private int maxIncome;

    public int mostProfitablePath(int[][] edges, int bob, int[] amount) {
        int n = amount.length;
        this.amount = amount;
        adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) {
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }

        // PHASE 1: compute Bob's arrival time at every node on his path to root 0.
        bobTime = new int[n];
        java.util.Arrays.fill(bobTime, Integer.MAX_VALUE);
        fillBobTimes(bob, -1, 0); // returns whether root found along this branch

        // PHASE 2: Alice DFS from root, time = depth.
        maxIncome = Integer.MIN_VALUE;
        aliceDfs(0, -1, 0, 0);
        return maxIncome;
    }

    // DFS to find the unique path from 'node' to root (0); set bobTime along it.
    private boolean fillBobTimes(int node, int parent, int time) {
        if (node == 0) {          // reached root: this node is on Bob's path at 'time'
            bobTime[node] = time;
            return true;
        }
        for (int next : adj.get(node)) {
            if (next == parent) continue;
            if (fillBobTimes(next, node, time + 1)) { // child leads to root
                bobTime[node] = time;                 // mark this node on Bob's path
                return true;
            }
        }
        return false; // dead end, not on Bob's path
    }

    private void aliceDfs(int node, int parent, int time, int income) {
        // decide Alice's share of this node's gate based on arrival timing vs Bob
        if (time < bobTime[node]) {
            income += amount[node];          // Alice strictly first -> full
        } else if (time == bobTime[node]) {
            income += amount[node] / 2;      // tie -> split (amount is even)
        }
        // else Bob arrived first -> Alice gets 0 here

        // determine if leaf (only neighbor is parent)
        boolean isLeaf = true;
        for (int next : adj.get(node)) {
            if (next != parent) {
                isLeaf = false;
                aliceDfs(next, node, time + 1, income);
            }
        }
        if (isLeaf) maxIncome = Math.max(maxIncome, income); // record at every leaf
    }

    public static void main(String[] args) {
        MostProfitablePathInATree s = new MostProfitablePathInATree();
        System.out.println(s.mostProfitablePath(
                new int[][]{{0, 1}, {1, 2}, {1, 3}, {3, 4}}, 3, new int[]{-2, 4, 2, -4, 6})); // 6
        System.out.println(s.mostProfitablePath(
                new int[][]{{0, 1}}, 1, new int[]{-7280, 2350})); // -7280
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Bob's path to root is unique (tree). Only count income at LEAVES (Alice must
   reach a leaf). On a tie both split (amount[i] is even so /2 is exact). Bob's gains are irrelevant. */
