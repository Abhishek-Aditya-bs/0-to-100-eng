/*
Problem 17: Closest Binary Search Tree Value  [Trees | Easy]
LeetCode: 270 - https://leetcode.com/problems/closest-binary-search-tree-value/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary search tree and a target value (a double), return the
value in the BST that is closest to target. If there are multiple closest values
(a tie), return the smallest such value.
Constraints: number of nodes in [1, 10^4]; 0 <= Node.val <= 10^9;
-10^9 <= target <= 10^9. It is guaranteed there is exactly one valid answer once
ties are broken by smallest value.
Example:
  Input:  root = [4,2,5,1,3], target = 3.714286
  Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Traverse every node of the tree (any order), track the value with the minimum
absolute difference |node.val - target|, breaking ties toward the smaller value.
This ignores the BST structure and always touches all N nodes. Correct but O(N)
time even though the ordering lets us discard half the tree at each step.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk down the BST like a search. At each node compare its value to the current
best (update best on a strictly smaller difference, or on a tie choose the
smaller value). Then move left if target < node.val, else move right — the BST
property guarantees the closer candidates lie in that direction, so we descend a
single root-to-leaf path. This is O(H): O(log N) for a balanced tree, O(N) worst
case for a skewed one, and uses O(1) extra space iteratively.
*/

class ClosestBinarySearchTreeValue {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public int closestValue(TreeNode root, double target) {
        int closest = root.val;                      // start with the root as best guess
        TreeNode node = root;
        while (node != null) {
            // Update if this node is strictly closer, OR equally close but smaller (tie-break).
            double curDiff = Math.abs(node.val - target);
            double bestDiff = Math.abs(closest - target);
            if (curDiff < bestDiff || (curDiff == bestDiff && node.val < closest)) {
                closest = node.val;
            }
            // BST descent: closer values lie toward target.
            node = target < node.val ? node.left : node.right;
        }
        return closest;
    }

    public static void main(String[] args) {
        ClosestBinarySearchTreeValue sol = new ClosestBinarySearchTreeValue();

        // [4,2,5,1,3]
        TreeNode root = new TreeNode(4,
                new TreeNode(2, new TreeNode(1), new TreeNode(3)),
                new TreeNode(5));

        System.out.println(sol.closestValue(root, 3.714286)); // 4
        System.out.println(sol.closestValue(root, 2.1));       // 2
        // tie example: target exactly between 4 and 5 (4.5) -> pick smaller, 4
        System.out.println(sol.closestValue(root, 4.5));       // 4
    }
}

/* COMPLEXITY: Time O(H) — single descent (O(log N) balanced, O(N) skewed);
   Space O(1) iterative.
   TIPS/GOTCHAS: Use double arithmetic for the difference to avoid int overflow
   with large vals; break ties toward the SMALLER value as the problem requires. */
