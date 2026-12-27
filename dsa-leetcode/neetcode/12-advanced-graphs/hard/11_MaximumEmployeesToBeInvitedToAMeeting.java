/*
Problem 11: Maximum Employees to Be Invited to a Meeting  [Advanced Graphs | Hard]
LeetCode: 2127 - https://leetcode.com/problems/maximum-employees-to-be-invited-to-a-meeting/

--- PROBLEM STATEMENT ---
A company is planning a meeting and has n employees numbered 0..n-1.
favorite[i] is the employee that employee i wants to sit next to. An employee
can be invited only if their favorite is also at the meeting and sits NEXT to
them. The table is circular (round), so everyone seated must have their
favorite directly beside them. Return the maximum number of employees that can
be invited.
Constraints: 2 <= n <= 1e5; 0 <= favorite[i] < n; favorite[i] != i.

Worked Example:
  Input:  favorite = [2, 2, 1, 2]
  Output: 3
  (Employees 0, 1, 3 all favorite 2, but only one neighbor pair fits; the
   structure is a "rho" shape pointing into a 2-cycle, giving 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Each employee points to exactly one favorite, forming a functional graph (every
node has out-degree 1). A naive attempt would try every subset of employees and
check if a valid circular seating exists, which is exponential 2^n and clearly
infeasible. Even trying to greedily build arrangements without exploiting the
graph structure leads to confusion because of the circular constraint.

--- OPTIMAL (how I'd explain it in an interview) ---
A functional graph decomposes into cycles with trees hanging off them. Two
seating shapes are valid: (1) any single cycle of length >= 3 can be seated
around the table, so the answer includes the largest such cycle; (2) for every
2-cycle (mutual pair a<->b), we can attach the longest chains of admirers
leading INTO a and into b, and crucially MULTIPLE such 2-cycle-plus-tails
components can be merged into ONE table. So the answer = max(longest cycle of
len>=3, sum over all 2-cycles of (2 + longestChainInto_a + longestChainInto_b)).
We compute longest incoming chains via topological sort (Kahn's, removing
in-degree-0 nodes layer by layer).
*/

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;

class MaximumEmployeesToBeInvitedToAMeeting {

    public int maximumInvitations(int[] favorite) {
        int n = favorite.length;

        // Step 1: topological sort (Kahn) to find longest chain ending at each node.
        int[] indeg = new int[n];
        for (int f : favorite) indeg[f]++;

        // depth[i] = longest chain of admirers leading INTO i (number of nodes incl. i).
        int[] depth = new int[n];
        Arrays.fill(depth, 1);

        Queue<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < n; i++) if (indeg[i] == 0) q.add(i);

        boolean[] removed = new boolean[n]; // nodes peeled off (i.e. part of trees, not cycles)
        while (!q.isEmpty()) {
            int u = q.poll();
            removed[u] = true;
            int v = favorite[u];                       // u points to its favorite v
            depth[v] = Math.max(depth[v], depth[u] + 1); // extend chain into v
            if (--indeg[v] == 0) q.add(v);
        }

        // Step 2: find cycles among the remaining (non-removed) nodes.
        int longestCycle = 0;   // best single cycle of length >= 3
        int twoCycleSum = 0;    // sum of all 2-cycle components (incl. attached chains)

        for (int i = 0; i < n; i++) {
            if (removed[i]) continue;                  // not on a cycle
            // walk the cycle starting at i, marking visited so we count once.
            int len = 0;
            int cur = i;
            while (!removed[cur]) {
                removed[cur] = true;                   // reuse 'removed' as visited marker
                cur = favorite[cur];
                len++;
            }
            if (len == 2) {
                // mutual pair a<->b: i and favorite[i]. Add both plus their best tails
                // (depth already counts the cycle node itself, so depth[a]+depth[b]).
                int a = i, b = favorite[i];
                twoCycleSum += depth[a] + depth[b];
            } else {
                longestCycle = Math.max(longestCycle, len);
            }
        }

        // Answer: either one big cycle, OR all 2-cycle chains merged onto one table.
        return Math.max(longestCycle, twoCycleSum);
    }

    public static void main(String[] args) {
        MaximumEmployeesToBeInvitedToAMeeting s = new MaximumEmployeesToBeInvitedToAMeeting();
        System.out.println(s.maximumInvitations(new int[]{2, 2, 1, 2})); // 3
        System.out.println(s.maximumInvitations(new int[]{1, 2, 0}));    // 3 (single 3-cycle)
        System.out.println(s.maximumInvitations(new int[]{3, 0, 1, 4, 1})); // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Two valid shapes - one large cycle (>=3) OR multiple 2-cycles
   each with their longest in-chains all combined onto a single round table. */
