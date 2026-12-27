/*
Problem 01: Closest Binary Search Tree Value II  [Trees | Hard]
LeetCode: 272 - https://leetcode.com/problems/closest-binary-search-tree-value-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary search tree, a target value, and an integer k,
return the k values in the BST that are closest to target. You may return
the answer in any order. It is guaranteed that there is only one unique set
of k values in the BST that are closest to the target.

Constraints:
- The number of nodes is n, with 1 <= k <= n <= 10^4.
- 0 <= Node.val <= 10^9, -10^9 <= target <= 10^9.

Example:
  Input: root = [4,2,5,1,3], target = 3.714286, k = 2
  Output: [4, 3]   (the two closest values to 3.714286 are 4 and 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is to do an in-order traversal collecting all n values into a
list (which comes out sorted because it's a BST), then sort those values by their
absolute distance to target and take the first k. That is O(n) to collect plus
O(n log n) to sort by distance, with O(n) extra space. It ignores the BST ordering
entirely so it wastes the structure, but it is trivially correct.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: an in-order traversal of a BST yields a sorted sequence, and the k
closest values to target must form a contiguous window in that sorted order. So I
do an in-order traversal pushing values onto a deque while maintaining size <= k;
once the deque is full, I compare the front (oldest, farthest-left) element's
distance to target against the new candidate's distance. If the new value is closer
I pop the front and push the new value; otherwise, because values only get larger,
I can stop early. This gives O(n) time worst case and O(k) space, using a sliding
window over the sorted traversal. (A two-pointer expansion around the closest value
also works.)
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

class ClosestBinarySearchTreeValueII {

    // Minimal BST node definition so the file compiles standalone.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public List<Integer> closestKValues(TreeNode root, double target, int k) {
        // Deque acts as a sliding window of the k closest values seen so far,
        // kept in ascending (in-order) order.
        Deque<Integer> window = new ArrayDeque<>();
        inorder(root, target, k, window);
        return new ArrayList<>(window);
    }

    private void inorder(TreeNode node, double target, int k, Deque<Integer> window) {
        if (node == null) return;

        // Visit left subtree first -> smallest values arrive first.
        inorder(node.left, target, k, window);

        if (window.size() < k) {
            // Window not yet full: just add the current value.
            window.addLast(node.val);
        } else {
            // Window full. Because traversal is ascending, the front is the
            // candidate most likely to be farther from target than current value.
            if (Math.abs(node.val - target) < Math.abs(window.peekFirst() - target)) {
                window.pollFirst();          // drop the now-farther front element
                window.addLast(node.val);    // keep the closer current value
            } else {
                // Current value is farther than the front, and all later (larger)
                // values are even farther -> we can stop the traversal entirely.
                return;
            }
        }

        // Visit right subtree (larger values).
        inorder(node.right, target, k, window);
    }

    public static void main(String[] args) {
        // Build BST:        4
        //                  / \
        //                 2   5
        //                / \
        //               1   3
        ClosestBinarySearchTreeValueII sol = new ClosestBinarySearchTreeValueII();
        TreeNode root = new TreeNode(4);
        root.left = new TreeNode(2);
        root.right = new TreeNode(5);
        root.left.left = new TreeNode(1);
        root.left.right = new TreeNode(3);

        System.out.println(sol.closestKValues(root, 3.714286, 2)); // [3, 4]
        System.out.println(sol.closestKValues(root, 2.0, 1));      // [2]
    }
}

/* COMPLEXITY: Time O(n) worst case (early stop helps in practice), Space O(k) for the window.
   TIPS/GOTCHAS: The k closest values are contiguous in sorted/in-order order; the early
   return after the front is closer than current relies on traversal being strictly ascending. */
