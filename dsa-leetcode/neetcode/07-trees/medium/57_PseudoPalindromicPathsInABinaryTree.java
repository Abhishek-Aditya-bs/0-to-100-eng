/*
Problem 57: Pseudo-Palindromic Paths in a Binary Tree  [Trees | Medium]
LeetCode: 1457 - https://leetcode.com/problems/pseudo-palindromic-paths-in-a-binary-tree/

--- PROBLEM STATEMENT ---
Given a binary tree where node values are digits from 1 to 9, a path from the root to a
leaf is "pseudo-palindromic" if at least one permutation of the node values in the path
is a palindrome. Return the number of pseudo-palindromic paths from the root to a leaf.
Constraints: nodes in [1, 1e5]; 1 <= Node.val <= 9.

Example:
  Input: root = [2,3,3,null,1,null,1]
  Output: 1
  (Paths: 2-3-1 and 2-3-1; the one where digit counts allow a palindrome counts.)
  Simpler example: root = [2,3,1,3,1,null,1] -> Output: 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive method enumerates each root-to-leaf path, stores its values in a list, then for
that list counts how many digit values occur an odd number of times. A path can be
permuted into a palindrome iff at most one digit has an odd count. Building and scanning a
fresh list/HashMap per path works but repeats counting work and uses O(path length) extra
space per leaf. Time is O(n) over all paths but with heavier constant overhead.

--- OPTIMAL (how I'd explain it in an interview) ---
Since values are only digits 1..9, represent the parity of each digit's count with a
9-bit bitmask, toggling bit (val) on the way down via XOR. A path is pseudo-palindromic
iff at most one bit is set, i.e. the mask is zero OR a power of two ((mask & (mask-1)) == 0).
DFS down, flip the bit for the current value, and when you reach a leaf test the mask.
This uses O(1) extra space per level and a single integer, O(n) time overall.
*/

class PseudoPalindromicPathsInABinaryTree {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public int pseudoPalindromicPaths(TreeNode root) {
        return dfs(root, 0);
    }

    // mask's bit i tracks the parity of count of digit i along the current path
    private int dfs(TreeNode node, int mask) {
        if (node == null) return 0;

        mask ^= (1 << node.val);                  // toggle parity for this digit

        if (node.left == null && node.right == null) {
            // leaf: palindromic permutation exists iff <=1 digit has odd count
            return (mask & (mask - 1)) == 0 ? 1 : 0;
        }
        return dfs(node.left, mask) + dfs(node.right, mask);
    }

    public static void main(String[] args) {
        PseudoPalindromicPathsInABinaryTree sol = new PseudoPalindromicPathsInABinaryTree();
        // Build: [2,3,1,3,1,null,1]
        TreeNode root = new TreeNode(2);
        root.left = new TreeNode(3);
        root.right = new TreeNode(1);
        root.left.left = new TreeNode(3);
        root.left.right = new TreeNode(1);
        root.right.right = new TreeNode(1);
        System.out.println("Pseudo-palindromic paths: " + sol.pseudoPalindromicPaths(root)); // 2

        // Build: [2,3,3,null,1,null,1]
        TreeNode r2 = new TreeNode(2);
        r2.left = new TreeNode(3);
        r2.right = new TreeNode(3);
        r2.left.right = new TreeNode(1);
        r2.right.right = new TreeNode(1);
        System.out.println("Pseudo-palindromic paths: " + sol.pseudoPalindromicPaths(r2)); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Parity bitmask + (mask & (mask-1)) == 0 checks "at most one odd-count digit"; works because vals are 1..9. */
