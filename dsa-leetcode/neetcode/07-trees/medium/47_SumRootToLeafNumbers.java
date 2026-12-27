/*
Problem 47: Sum Root to Leaf Numbers  [Trees | Medium]
LeetCode: 129 - https://leetcode.com/problems/sum-root-to-leaf-numbers/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree containing digits from 0 to 9 only. Each root-to-leaf
path represents a number (e.g. path 1->2->3 represents 123). Return the total sum of all
root-to-leaf numbers. A leaf is a node with no children. The answer fits in a 32-bit int.
Constraints: nodes in [1, 1000]; 0 <= Node.val <= 9; tree depth <= 10.
Example:
  Input:  root = [1,2,3]
          1
         / \
        2   3
  Output: 25    (path 1->2 = 12, path 1->3 = 13, sum = 25)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every root-to-leaf path by DFS, building each path as a string or list of digits,
then parse each completed path into an integer and add them up. This works but wastes memory
storing whole paths and re-parses digits at every leaf; time is O(n) but with extra O(h) per
path for string building and conversion.

--- OPTIMAL (how I'd explain it in an interview) ---
Carry a running "current number" down the tree. At each node compute cur = cur*10 + node.val.
If the node is a leaf, that cur IS one complete root-to-leaf number, so add it to the total.
Otherwise recurse into children passing cur forward. This is a single DFS, O(n) time, O(h)
stack space, with no string building. (An iterative stack of (node, cur) pairs works too.)
*/

class SumRootToLeafNumbers {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public int sumNumbers(TreeNode root) {
        return dfs(root, 0);
    }

    private int dfs(TreeNode node, int cur) {
        if (node == null) return 0;
        cur = cur * 10 + node.val;                 // extend the number with this digit
        if (node.left == null && node.right == null) return cur; // leaf -> finished number
        return dfs(node.left, cur) + dfs(node.right, cur);       // sum both branches
    }

    public static void main(String[] args) {
        SumRootToLeafNumbers s = new SumRootToLeafNumbers();

        // [1,2,3]
        TreeNode r = new TreeNode(1);
        r.left = new TreeNode(2);
        r.right = new TreeNode(3);
        System.out.println("Sum -> " + s.sumNumbers(r)); // 25

        // [4,9,0,5,1] -> 495 + 491 + 40 = 1026
        TreeNode r2 = new TreeNode(4);
        r2.left = new TreeNode(9);
        r2.right = new TreeNode(0);
        r2.left.left = new TreeNode(5);
        r2.left.right = new TreeNode(1);
        System.out.println("Sum -> " + s.sumNumbers(r2)); // 1026
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Only ADD at leaves (both children null), not at every node, otherwise prefix
   numbers get double-counted. Passing cur by value keeps each path independent. */
