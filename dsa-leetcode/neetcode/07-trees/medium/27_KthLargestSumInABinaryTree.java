/*
Problem 27: Kth Largest Sum in a Binary Tree  [Trees | Medium]
LeetCode: 2583 - https://leetcode.com/problems/kth-largest-sum-in-a-binary-tree/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree and a positive integer k. The level sum in the
tree is the sum of the values of the nodes that are on the SAME level. Return the kth
LARGEST level sum in the tree (not necessarily distinct). If there are fewer than k
levels in the tree, return -1.
Constraints: nodes in [2, 10^5]; 1 <= Node.val <= 10^6; 1 <= k <= number of levels.
(k can exceed levels -> return -1.)
Example:
  Input: root = [5,8,9,2,1,3,7,4,6], k = 2
  Output: 13   (level sums: 5, 17, 13; 2nd largest is 13)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compute every level sum with a BFS, store them in a list, then fully sort the list in
descending order and return the element at index k-1 (or -1 if the list is shorter than
k). With L levels this sorting step is O(L log L), which is fine, but if instead you
re-scan for the max k times that becomes O(L*k). The straightforward sort approach is
already acceptable; the only waste is sorting all sums when we only need the kth.

--- OPTIMAL (how I'd explain it in an interview) ---
BFS the tree level by level, accumulating each level's sum, and feed those sums into a
min-heap of capacity k. Whenever the heap exceeds size k, pop the smallest. After
processing all levels the heap's root (smallest of the k retained) is the kth largest
sum. If we processed fewer than k levels, return -1. This keeps heap operations at
O(log k) and avoids sorting all level sums, giving O(n + L log k) time.
*/

import java.util.*;

class KthLargestSumInABinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public long kthLargestLevelSum(TreeNode root, int k) {
        // Min-heap keeps the k largest level sums seen so far
        PriorityQueue<Long> minHeap = new PriorityQueue<>();
        Queue<TreeNode> queue = new LinkedList<>();
        if (root != null) queue.offer(root);

        while (!queue.isEmpty()) {
            int size = queue.size();
            long levelSum = 0;
            for (int i = 0; i < size; i++) {
                TreeNode node = queue.poll();
                levelSum += node.val;                 // use long to avoid overflow
                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
            minHeap.offer(levelSum);
            if (minHeap.size() > k) minHeap.poll();   // drop the smallest, keep top-k
        }

        // Fewer than k levels => not enough sums
        if (minHeap.size() < k) return -1;
        return minHeap.peek();                        // smallest among the k largest
    }

    public static void main(String[] args) {
        KthLargestSumInABinaryTree sol = new KthLargestSumInABinaryTree();

        // Build [5,8,9,2,1,3,7,4,6]
        TreeNode root = new TreeNode(5);
        root.left = new TreeNode(8);
        root.right = new TreeNode(9);
        root.left.left = new TreeNode(2);
        root.left.right = new TreeNode(1);
        root.right.left = new TreeNode(3);
        root.right.right = new TreeNode(7);
        root.left.left.left = new TreeNode(4);
        root.left.left.right = new TreeNode(6);

        System.out.println(sol.kthLargestLevelSum(root, 2)); // 13
        System.out.println(sol.kthLargestLevelSum(root, 10)); // -1 (only 4 levels)
    }
}

/* COMPLEXITY: Time O(n + L log k) (L levels), Space O(n) queue + O(k) heap.
   TIPS/GOTCHAS: Use long for level sums (up to ~10^5 nodes * 10^6). Return -1 when the
   tree has fewer than k levels. A size-k min-heap beats sorting all level sums. */
