/*
Problem 26: Minimum Number of Operations to Sort a Binary Tree by Level  [Trees | Medium]
LeetCode: 2471 - https://leetcode.com/problems/minimum-number-of-operations-to-sort-a-binary-tree-by-level/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree with UNIQUE values. In one operation you can
choose any two nodes at the SAME level and swap their values. Return the minimum number
of operations needed to make the values at each level sorted in strictly increasing
order (left to right).
Constraints: nodes in [1, 10^5]; 1 <= Node.val <= 10^5; all values unique.
Example:
  Input: root = [1,4,3,7,6,8,5,null,null,null,null,9,null,10]
  Output: 3
  (level [4,3] needs 1 swap; level [7,6,8,5] needs 2 swaps; total 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each level, one naive way to count swaps is repeated selection sort: scan for the
smallest misplaced value, swap it into place, increment a counter, and repeat until the
level is sorted. That counts swaps correctly but each level costs O(k^2) for k nodes,
so the total can degrade to O(n^2) when levels are wide. Correct but slow.

--- OPTIMAL (how I'd explain it in an interview) ---
The minimum number of swaps to sort an array equals (number of elements) minus (number
of cycles in the permutation that maps each element to its sorted position). For each
level: BFS-collect the values, determine each value's target index (via sorting or a
value->rank map), then follow cycles in this permutation marking visited positions. A
cycle of length L costs L-1 swaps. Sum (size - cycles) over all levels. This is
O(n log n) overall, dominated by sorting each level.
*/

import java.util.*;

class MinimumNumberOfOperationsToSortABinaryTreeByLevel {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public int minimumOperations(TreeNode root) {
        int totalSwaps = 0;
        Queue<TreeNode> queue = new LinkedList<>();
        if (root != null) queue.offer(root);

        while (!queue.isEmpty()) {
            int size = queue.size();
            int[] level = new int[size];
            for (int i = 0; i < size; i++) {
                TreeNode node = queue.poll();
                level[i] = node.val;
                if (node.left != null) queue.offer(node.left);
                if (node.right != null) queue.offer(node.right);
            }
            totalSwaps += minSwapsToSort(level); // count swaps for this level
        }
        return totalSwaps;
    }

    // Min swaps to sort arr = n - (number of cycles in the position permutation)
    private int minSwapsToSort(int[] arr) {
        int n = arr.length;
        // target[i] = index where arr[i] should go once the level is sorted
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        // Sort indices by their value so we know the rank (sorted position) of each
        Arrays.sort(idx, (a, b) -> Integer.compare(arr[a], arr[b]));

        int[] target = new int[n];           // target[currentIndex] = sortedIndex
        for (int sortedPos = 0; sortedPos < n; sortedPos++) target[idx[sortedPos]] = sortedPos;

        boolean[] visited = new boolean[n];
        int swaps = 0;
        for (int i = 0; i < n; i++) {
            if (visited[i] || target[i] == i) continue; // already placed or fixed point
            int cycleLen = 0, j = i;
            while (!visited[j]) {             // walk the cycle
                visited[j] = true;
                j = target[j];
                cycleLen++;
            }
            swaps += cycleLen - 1;            // a cycle of length L needs L-1 swaps
        }
        return swaps;
    }

    public static void main(String[] args) {
        MinimumNumberOfOperationsToSortABinaryTreeByLevel sol =
            new MinimumNumberOfOperationsToSortABinaryTreeByLevel();

        // Build [1,4,3,7,6,8,5,null,null,null,null,9,null,10]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(4);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(7);
        root.left.right = new TreeNode(6);
        root.right.left = new TreeNode(8);
        root.right.right = new TreeNode(5);
        // level-3 children: 6 -> [9], 8 -> [10]
        root.left.right.left = new TreeNode(9);
        root.right.left.right = new TreeNode(10);

        System.out.println(sol.minimumOperations(root)); // 3

        // Simple [1,3,2,7,6,5,4]: level [3,2]->1, level [7,6,5,4]->2 => 3
        TreeNode r2 = new TreeNode(1);
        r2.left = new TreeNode(3); r2.right = new TreeNode(2);
        r2.left.left = new TreeNode(7); r2.left.right = new TreeNode(6);
        r2.right.left = new TreeNode(5); r2.right.right = new TreeNode(4);
        System.out.println(sol.minimumOperations(r2)); // 3
    }
}

/* COMPLEXITY: Time O(n log n) (sorting each level), Space O(n).
   TIPS/GOTCHAS: Key formula — min swaps = n - cycleCount. Sort INDICES (not values) so
   you can map each original position to its sorted rank, then count permutation cycles. */
