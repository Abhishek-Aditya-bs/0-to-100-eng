/*
Problem 11: Convert Sorted Array to Binary Search Tree  [Trees | Easy]
LeetCode: 108 - https://leetcode.com/problems/convert-sorted-array-to-binary-search-tree/

--- PROBLEM STATEMENT ---
Given an integer array nums sorted in ascending order, convert it to a
height-balanced binary search tree (BST). A height-balanced tree is one where
the depths of the two subtrees of every node differ by at most 1.
Constraints: 1 <= nums.length <= 10^4; nums is sorted in strictly increasing
order; -10^4 <= nums[i] <= 10^4.
Example:
  Input:  nums = [-10,-3,0,5,9]
  Output: [0,-3,9,-10,null,5]  (any valid height-balanced BST is accepted)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to insert elements one-by-one into a BST. But inserting a sorted
array sequentially produces a degenerate (linked-list-like) tree of height N,
which is NOT height-balanced. To keep it balanced you'd have to do AVL/red-black
rotations on each insert, costing O(N log N) and a lot of complexity. The plain
sequential-insert approach is O(N^2) worst case for height and not balanced, so
it fails the requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the array is already sorted, the middle element is the natural root: it
splits the array into a left half (smaller values) and a right half (larger
values), each of which recursively forms a balanced subtree. Pick mid as root,
recurse on [lo, mid-1] for the left child and [mid+1, hi] for the right child.
This guarantees balance since both halves differ in size by at most one. It's a
single divide-and-conquer pass, O(N) time.
*/

class ConvertSortedArrayToBinarySearchTree {

    // Minimal binary-tree node so the file compiles standalone.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public TreeNode sortedArrayToBST(int[] nums) {
        return build(nums, 0, nums.length - 1); // recurse over full index range
    }

    private TreeNode build(int[] nums, int lo, int hi) {
        if (lo > hi) return null;               // empty range -> no node
        int mid = lo + (hi - lo) / 2;           // middle becomes the balanced root
        TreeNode root = new TreeNode(nums[mid]); // create node from mid value
        root.left = build(nums, lo, mid - 1);   // left half -> left subtree
        root.right = build(nums, mid + 1, hi);  // right half -> right subtree
        return root;
    }

    // Helper: level-order print to visualize the resulting tree shape.
    private static void printLevelOrder(TreeNode root) {
        java.util.Queue<TreeNode> q = new java.util.LinkedList<>();
        q.add(root);
        StringBuilder sb = new StringBuilder("[");
        while (!q.isEmpty()) {
            TreeNode n = q.poll();
            if (n == null) { sb.append("null,"); continue; }
            sb.append(n.val).append(",");
            q.add(n.left);
            q.add(n.right);
        }
        // trim trailing structural nulls for a cleaner display
        String s = sb.toString().replaceAll("(null,)+$", "").replaceAll(",$", "") + "]";
        System.out.println(s);
    }

    public static void main(String[] args) {
        ConvertSortedArrayToBinarySearchTree sol = new ConvertSortedArrayToBinarySearchTree();

        TreeNode t1 = sol.sortedArrayToBST(new int[]{-10, -3, 0, 5, 9});
        printLevelOrder(t1); // e.g. [0,-10,5,null,-3,null,9]

        TreeNode t2 = sol.sortedArrayToBST(new int[]{1, 3});
        printLevelOrder(t2); // e.g. [3,1] or [1,null,3]
    }
}

/* COMPLEXITY: Time O(N) (each element visited once), Space O(log N) recursion
   stack for the balanced tree (O(N) counting the output nodes).
   TIPS/GOTCHAS: Use lo + (hi-lo)/2 to avoid int overflow; any mid choice
   (left or right of center for even halves) yields a valid balanced BST. */
