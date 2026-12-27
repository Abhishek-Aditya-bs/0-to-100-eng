/*
Problem 17: Construct String From Binary Tree  [Trees | Medium]
LeetCode: 606 - https://leetcode.com/problems/construct-string-from-binary-tree/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, construct a string consisting of parenthesis and integers from a
preorder traversal, then return it. Omit all empty parenthesis pairs that do NOT affect the
one-to-one mapping between the string and the original tree.

Rule that follows from "omit only unnecessary pairs":
  - A null left child is represented as "()" ONLY when there is a non-null right child (so the
    right child isn't mistaken for the left). Otherwise omit it.
  - A null right child is always omitted.

Constraints:
  - Number of nodes is in [1, 10^4]. -1000 <= Node.val <= 1000.

Example:
  Input:  root = [1, 2, 3, 4]   (1->left 2 (2->left 4), 1->right 3)
  Output: "1(2(4))(3)"
  Note:   [1,2,3,null,4] -> "1(2()(4))(3)" because here 2 has a null LEFT but a non-null RIGHT.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate a "full" preorder string that always emits "()" for every null child, then post-process
to strip the redundant empty pairs. This needs an extra cleanup pass / regex over the produced
string and is more error-prone, though still O(n) overall.

--- OPTIMAL (how I'd explain it in an interview) ---
Single preorder DFS that decides per node whether to emit parentheses. Append the node value;
if it has a left child OR a right child, wrap the left subtree in "( ... )", emitting "()" when
left is null but right exists; then wrap the right subtree only if it is non-null. If a node is a
leaf, emit nothing extra. Using a StringBuilder gives O(n) time and O(n) output (O(h) stack).
*/

class ConstructStringFromBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
        TreeNode(int val, TreeNode left, TreeNode right) { this.val = val; this.left = left; this.right = right; }
    }

    public String tree2str(TreeNode root) {
        StringBuilder sb = new StringBuilder();
        build(root, sb);
        return sb.toString();
    }

    private void build(TreeNode node, StringBuilder sb) {
        if (node == null) return;
        sb.append(node.val); // preorder: value first

        // We need a "(left)" group if there is a left child, OR if there is a right child
        // (in which case we must emit "()" to preserve position).
        if (node.left != null || node.right != null) {
            sb.append('(');
            build(node.left, sb); // emits nothing if left is null -> yields "()"
            sb.append(')');
        }
        // Right child only gets its own group when it actually exists.
        if (node.right != null) {
            sb.append('(');
            build(node.right, sb);
            sb.append(')');
        }
    }

    public static void main(String[] args) {
        ConstructStringFromBinaryTree sol = new ConstructStringFromBinaryTree();

        // [1,2,3,4]: 1 -> (left 2 -> (left 4)), (right 3)  => "1(2(4))(3)"
        TreeNode t1 = new TreeNode(1,
                new TreeNode(2, new TreeNode(4), null),
                new TreeNode(3));
        System.out.println(sol.tree2str(t1)); // 1(2(4))(3)

        // [1,2,3,null,4]: 2 has null left but non-null right 4 => "1(2()(4))(3)"
        TreeNode t2 = new TreeNode(1,
                new TreeNode(2, null, new TreeNode(4)),
                new TreeNode(3));
        System.out.println(sol.tree2str(t2)); // 1(2()(4))(3)
    }
}

/* COMPLEXITY: Time O(n), Space O(n) output + O(h) recursion stack.
   TIPS/GOTCHAS: The ONLY tricky case is null-left-but-non-null-right, which forces an explicit "()".
   A trailing null right child is always dropped. Build with StringBuilder, not string concatenation. */
