/*
Problem 16: Evaluate Boolean Binary Tree  [Trees | Easy]
LeetCode: 2331 - https://leetcode.com/problems/evaluate-boolean-binary-tree/

--- PROBLEM STATEMENT ---
You are given the root of a full binary tree (every node has either 0 or 2
children) with the following representation:
  - Leaf nodes have value 0 (False) or 1 (True).
  - Non-leaf nodes have value 2 (boolean OR) or 3 (boolean AND).
Evaluate the tree: a leaf evaluates to its boolean value; a non-leaf node applies
its operator (OR / AND) to the evaluations of its two children. Return the
resulting boolean.
Constraints: number of nodes in [1, 1000]; leaf Node.val in {0,1}; non-leaf
Node.val in {2,3}.
Example:
  Input:  root = [2,1,3,null,null,0,1]
  Output: true
  (root OR: left leaf 1(True), right AND(0,1)=False -> True OR False = True)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There's no slower meaningful alternative; you must look at every node to know its
contribution. A "brute" mindset would be to flatten the expression tree into an
infix/postfix string and then run a separate expression evaluator over it, which
adds parsing overhead and extra space for the serialized form without any
benefit. That's still O(N) work but with needless intermediate structures.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse post-order: evaluate left and right children first, then combine at the
current node. If a node is a leaf (val 0 or 1, equivalently no children), return
val == 1. If it's an OR node (val 2), return leftResult OR rightResult; if AND
(val 3), return leftResult AND rightResult. Because it's a full binary tree, every
non-leaf has exactly two children, so the recursion is clean. One DFS pass, O(N).
*/

class EvaluateBooleanBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode l, TreeNode r) { this.val = val; left = l; right = r; }
    }

    public boolean evaluateTree(TreeNode root) {
        // Leaf node: value is the boolean itself (0 -> false, 1 -> true).
        if (root.left == null && root.right == null) return root.val == 1;
        boolean left = evaluateTree(root.left);    // evaluate left subtree
        boolean right = evaluateTree(root.right);  // evaluate right subtree
        if (root.val == 2) return left || right;   // 2 = OR
        return left && right;                       // 3 = AND
    }

    public static void main(String[] args) {
        EvaluateBooleanBinaryTree sol = new EvaluateBooleanBinaryTree();

        // [2,1,3,null,null,0,1]: OR(1, AND(0,1)) = OR(true, false) = true
        TreeNode root = new TreeNode(2,
                new TreeNode(1),
                new TreeNode(3, new TreeNode(0), new TreeNode(1)));
        System.out.println(sol.evaluateTree(root)); // true

        // AND(1, OR(1,0)) = AND(true, true) = true
        TreeNode root2 = new TreeNode(3,
                new TreeNode(1),
                new TreeNode(2, new TreeNode(1), new TreeNode(0)));
        System.out.println(sol.evaluateTree(root2)); // true
    }
}

/* COMPLEXITY: Time O(N) one visit per node; Space O(H) recursion stack.
   TIPS/GOTCHAS: It's a FULL binary tree, so checking either child for null
   reliably identifies leaves. Map values carefully: 0/1 are leaves, 2=OR, 3=AND. */
