/*
Problem 10: Largest BST Subtree  [Trees | Medium]
LeetCode: 333 - https://leetcode.com/problems/largest-bst-subtree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, find the size (number of nodes) of the LARGEST
subtree which is also a Binary Search Tree (BST), where the largest means the subtree
with the most nodes. A subtree must include all of a node's descendants.
A valid BST: for every node, all left-subtree values are STRICTLY less and all
right-subtree values are STRICTLY greater.
Follow up: can you do it in O(N) time?

Constraints:
- Number of nodes is in range [0, 10^4].
- -10^4 <= Node.val <= 10^4.

Example:
  Input:  root = [10,5,15,1,8,null,7]
            10
           /  \
          5    15
         / \     \
        1   8     7
  Output: 3
  (The largest BST subtree is the one rooted at 5: {1,5,8}, size 3. The whole tree is
   not a BST because 7 sits in 10's right subtree but 7 < 10.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach checks, for every node, whether the entire subtree rooted there is a valid
BST (a full traversal verifying the min/max bounds) and if so records its size, keeping the
maximum. Each node triggers an O(size) validation, so the worst case is O(N^2) time with O(H)
stack. It is straightforward but revalidates overlapping subtrees over and over.

--- OPTIMAL (how I'd explain it in an interview) ---
The O(N) insight is a single post-order DFS where each node returns three facts about its
subtree: its size, its minimum value, and its maximum value (and implicitly whether it is a
valid BST). A node forms a valid BST iff both children are valid BSTs AND node.val is strictly
greater than the left subtree's max and strictly less than the right subtree's min. When valid,
its size = leftSize + rightSize + 1 and I update a global best; when invalid I propagate a
sentinel so any ancestor is also marked invalid. Each node is visited once: O(N) time, O(H) stack.
*/

class LargestBSTSubtree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private int best = 0; // size of the largest BST subtree found

    public int largestBSTSubtree(TreeNode root) {
        best = 0;
        dfs(root);
        return best;
    }

    // returns int[]{isBST(1/0), size, min, max} for the subtree rooted at node
    private int[] dfs(TreeNode node) {
        if (node == null) {
            // empty subtree: a BST of size 0; min=+inf, max=-inf so any parent passes the bound check
            return new int[]{1, 0, Integer.MAX_VALUE, Integer.MIN_VALUE};
        }

        int[] l = dfs(node.left);
        int[] r = dfs(node.right);

        // valid BST iff both children are BSTs and value fits strictly between left.max and right.min
        if (l[0] == 1 && r[0] == 1 && node.val > l[3] && node.val < r[2]) {
            int size = l[1] + r[1] + 1;
            best = Math.max(best, size);
            int subMin = Math.min(node.val, l[2]); // smallest value in this subtree
            int subMax = Math.max(node.val, r[3]); // largest value in this subtree
            return new int[]{1, size, subMin, subMax};
        }

        // not a BST: mark invalid; size/min/max no longer matter for ancestors
        return new int[]{0, 0, 0, 0};
    }

    public static void main(String[] args) {
        LargestBSTSubtree sol = new LargestBSTSubtree();

        // Build:    10
        //          /  \
        //         5    15
        //        / \     \
        //       1   8     7
        TreeNode root = new TreeNode(10);
        root.left = new TreeNode(5);
        root.right = new TreeNode(15);
        root.left.left = new TreeNode(1);
        root.left.right = new TreeNode(8);
        root.right.right = new TreeNode(7);

        System.out.println(sol.largestBSTSubtree(root)); // 3  ({1,5,8})

        // A fully-valid BST returns its full size
        TreeNode bst = new TreeNode(2);
        bst.left = new TreeNode(1);
        bst.right = new TreeNode(3);
        System.out.println(sol.largestBSTSubtree(bst)); // 3
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: For null return min=+INF, max=-INF so leaf bound checks pass naturally.
   BST here is STRICT (no duplicates allowed across the boundary) — use > and <, not >= / <=. */
