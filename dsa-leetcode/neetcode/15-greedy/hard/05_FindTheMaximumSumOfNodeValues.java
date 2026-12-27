/*
Problem 05: Find the Maximum Sum of Node Values  [Greedy | Hard]
LeetCode: 3068 - https://leetcode.com/problems/find-the-maximum-sum-of-node-values/

--- PROBLEM STATEMENT ---
There is an undirected tree with n nodes (0..n-1), given as an edges list, plus
an integer k and a 0-indexed array nums (node values). Any number of times you
may pick an edge (u, v) and replace BOTH nums[u] and nums[v] with nums[u]^k and
nums[v]^k (bitwise XOR with k). Return the MAXIMUM possible sum of all node
values after performing any number of such operations.

Constraints: 2 <= n <= 2*10^4 ; 1 <= k <= 10^9 ; 0 <= nums[i] <= 10^9 ;
edges describe a valid tree.

Example:
  Input:  nums = [1,2,1], k = 3, edges = [[0,1],[0,2]]
  Output: 6
  XOR edge (0,2): nums -> [2,2,2], sum = 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively you'd think the tree structure constrains which nodes can be XORed, so
you'd try DFS/DP over the tree tracking, per subtree, whether the current node
has been "XOR-toggled" by an edge to its parent, choosing the better of toggled
vs not at each node. That tree DP is O(n) but more involved; a truly naive
search over all subsets of edge operations is exponential. Either way it's
overkill once you see the real structure of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: because the tree is connected, you can XOR ANY two chosen nodes
together (route the operation along the path between them; intermediate nodes
get XORed twice and cancel out). So the only real constraint is that the total
number of XOR-applied nodes must be EVEN. Thus the problem reduces to: pick an
even-sized subset of nodes to apply ^k, maximizing the sum. For each node the
"gain" of applying ^k is (nums[i]^k - nums[i]). Greedily apply ^k to every node
with positive gain. If that count is odd, sacrifice the single smallest-magnitude
gain swap (the cheapest one to add or drop) to restore even parity. O(n) with a
running track of the minimum absolute gain.
*/

class FindTheMaximumSumOfNodeValues {
    public long maximumValueSum(int[] nums, int k, int[][] edges) {
        long total = 0;
        int positiveCount = 0;        // how many nodes we chose to XOR
        int minAbsGain = Integer.MAX_VALUE; // cheapest flip-decision to reverse

        for (int v : nums) {
            int gain = (v ^ k) - v;   // change in this node's value if we XOR it
            if (gain > 0) {
                total += (v ^ k);     // beneficial: take the XORed value
                positiveCount++;
            } else {
                total += v;           // not beneficial: keep original
            }
            // Track the smallest |gain|: the least costly node to flip our decision on.
            minAbsGain = Math.min(minAbsGain, Math.abs(gain));
        }

        // We can only apply ^k to an EVEN number of nodes. If odd, undo/add the
        // cheapest single decision (costs minAbsGain in the worst case).
        if ((positiveCount & 1) == 1) {
            total -= minAbsGain;
        }
        return total;
    }

    public static void main(String[] args) {
        FindTheMaximumSumOfNodeValues s = new FindTheMaximumSumOfNodeValues();
        System.out.println(s.maximumValueSum(new int[]{1, 2, 1}, 3,
                new int[][]{{0, 1}, {0, 2}}));            // 6
        System.out.println(s.maximumValueSum(new int[]{2, 3}, 7,
                new int[][]{{0, 1}}));                    // 9 (5^... -> 5+4=9)
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (edges are not even needed beyond knowing
   it's a connected tree). TIPS/GOTCHAS: The parity argument is the whole trick—
   any even subset is achievable. Adjusting by minAbsGain fixes odd parity. */
