/*
Problem 44: Unique Binary Search Trees  [Trees | Medium]
LeetCode: 96 - https://leetcode.com/problems/unique-binary-search-trees/

--- PROBLEM STATEMENT ---
Given an integer n, return the number of structurally unique BSTs (binary search trees)
which have exactly n nodes of unique values from 1 to n.
Constraints: 1 <= n <= 19.
Example:
  Input:  n = 3
  Output: 5     (the 5 structurally unique BSTs holding values 1,2,3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively try every value i in 1..n as the root. With i as root, the values 1..i-1 form
the left subtree and i+1..n form the right subtree, and the count is the product of the
counts of those two subproblems. Summing over all roots gives the answer. Done as plain
recursion with no caching this recomputes the same subproblem sizes exponentially many
times, which is roughly Catalan-number blowup time.

--- OPTIMAL (how I'd explain it in an interview) ---
The count depends only on the NUMBER of nodes, not their actual values, so this is the
Catalan number. Let dp[k] = number of unique BSTs with k nodes. For a tree of k nodes,
pick each position j (1..k) as the root: left subtree has j-1 nodes, right has k-j nodes,
contributing dp[j-1]*dp[k-j]. So dp[k] = sum over j of dp[j-1]*dp[k-j], with dp[0]=dp[1]=1.
Bottom-up DP gives O(n^2) time, O(n) space.
*/

class UniqueBinarySearchTrees {

    public int numTrees(int n) {
        int[] dp = new int[n + 1];
        dp[0] = 1;                 // empty tree counts as one structure
        if (n >= 1) dp[1] = 1;     // single node -> one tree
        // Build counts for trees of size k = 2..n.
        for (int k = 2; k <= n; k++) {
            for (int j = 1; j <= k; j++) {
                // j is the root: left has j-1 nodes, right has k-j nodes.
                dp[k] += dp[j - 1] * dp[k - j];
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        UniqueBinarySearchTrees s = new UniqueBinarySearchTrees();
        System.out.println("n=3 -> " + s.numTrees(3)); // 5
        System.out.println("n=1 -> " + s.numTrees(1)); // 1
        System.out.println("n=4 -> " + s.numTrees(4)); // 14
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: This is the nth Catalan number; answer depends only on node COUNT, not the
   values. Initialize dp[0]=1 so leaf/empty subtrees multiply correctly. */
