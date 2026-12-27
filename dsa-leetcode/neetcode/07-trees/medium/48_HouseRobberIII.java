/*
Problem 48: House Robber III  [Trees | Medium]
LeetCode: 337 - https://leetcode.com/problems/house-robber-iii/

--- PROBLEM STATEMENT ---
The thief found a binary tree of houses; root is the entrance. A house's children are the
only houses directly connected to it. If TWO directly-linked houses are robbed on the same
night the police are alerted. Given the root, return the maximum amount of money the thief
can rob without robbing two directly-connected houses (parent and child).
Constraints: nodes in [1, 10^4]; 0 <= Node.val <= 10^4.
Example:
  Input:  root = [3,2,3,null,3,null,1]
              3
             / \
            2   3
             \   \
              3   1
  Output: 7    (rob 3 (root) + 3 + 1 = 7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node decide rob-or-skip. If I rob this node I cannot rob its children but can rob
its grandchildren; if I skip it I take the best of its children. Naive recursion recomputes
grandchildren subtrees from both the "rob" and "skip" branches of the parent, causing
overlapping recomputation and roughly exponential blow-up. Memoizing each node's best value
in a HashMap fixes the time to O(n) but costs extra map space.

--- OPTIMAL (how I'd explain it in an interview) ---
Bottom-up DFS returning a pair {robThis, skipThis} for each node. skipThis = max(childRob,
childSkip) summed over children (children are free to do whatever is best). robThis =
node.val + leftSkip + rightSkip (cannot rob the children if I rob the node). The answer at
the root is max(robRoot, skipRoot). This is a single post-order traversal, O(n) time and
O(h) stack space, with no memo map needed.
*/

class HouseRobberIII {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public int rob(TreeNode root) {
        int[] best = dfs(root);          // {robThisNode, skipThisNode}
        return Math.max(best[0], best[1]);
    }

    // Returns [moneyIfRobNode, moneyIfSkipNode].
    private int[] dfs(TreeNode node) {
        if (node == null) return new int[]{0, 0};
        int[] left = dfs(node.left);
        int[] right = dfs(node.right);
        // Rob this node: take its value but children must be skipped.
        int robThis = node.val + left[1] + right[1];
        // Skip this node: each child independently picks its own best.
        int skipThis = Math.max(left[0], left[1]) + Math.max(right[0], right[1]);
        return new int[]{robThis, skipThis};
    }

    public static void main(String[] args) {
        HouseRobberIII s = new HouseRobberIII();

        // [3,2,3,null,3,null,1]
        TreeNode r = new TreeNode(3);
        r.left = new TreeNode(2);
        r.right = new TreeNode(3);
        r.left.right = new TreeNode(3);
        r.right.right = new TreeNode(1);
        System.out.println("Max rob -> " + s.rob(r)); // 7

        // [3,4,5,1,3,null,1] -> 9 (rob 4 + 5 = 9)
        TreeNode r2 = new TreeNode(3);
        r2.left = new TreeNode(4);
        r2.right = new TreeNode(5);
        r2.left.left = new TreeNode(1);
        r2.left.right = new TreeNode(3);
        r2.right.right = new TreeNode(1);
        System.out.println("Max rob -> " + s.rob(r2)); // 9
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Return BOTH rob/skip values per node so the parent can choose; if you only
   return one number you'd need a memo map. When skipping, children may still be robbed. */
