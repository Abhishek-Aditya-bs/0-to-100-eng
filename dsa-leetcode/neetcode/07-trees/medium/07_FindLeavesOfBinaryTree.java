/*
Problem 07: Find Leaves of Binary Tree  [Trees | Medium]
LeetCode: 366 - https://leetcode.com/problems/find-leaves-of-binary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the root of a binary tree, collect the tree's nodes as if repeatedly doing this:
  - Collect ALL the leaves.
  - Remove all the collected leaves.
  - Repeat until the tree is empty.
Return a list of lists, where the i-th inner list contains the values removed in the
i-th round (i.e. grouped by the order in which leaves are peeled off).

Constraints:
- Number of nodes is in range [1, 100].
- -100 <= Node.val <= 100.

Example:
  Input:  root = [1,2,3,4,5]
            1
           / \
          2   3
         / \
        4   5
  Output: [[4,5,3],[2],[1]]
  (Round 1 leaves: 4,5,3. Remove them. Round 2 leaf: 2. Remove. Round 3: 1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive simulation repeatedly scans the whole tree to find current leaves, records them,
and physically detaches them by nulling their parent pointers, then loops again. Each round
costs O(N) and there can be O(N) rounds for a skewed tree, so the total is about O(N^2) time
with O(H) stack. It directly mirrors the problem statement but wastes work re-scanning surviving
nodes every round.

--- OPTIMAL (how I'd explain it in an interview) ---
The insight is that the round in which a node is removed equals its HEIGHT measured from the
bottom (leaves have height 0). A node's height is 1 + max(height(left), height(right)). So a
single post-order DFS computes each node's bottom-up height and uses it as an index into the
result list, appending the node's value to the bucket for that height. Because heights are
assigned in increasing order, each bucket is the corresponding peel round. This is O(N) time
and O(H) stack space.
*/

import java.util.*;

class FindLeavesOfBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public List<List<Integer>> findLeaves(TreeNode root) {
        List<List<Integer>> res = new ArrayList<>();
        dfs(root, res);
        return res;
    }

    // returns the bottom-up height of node (leaf = 0); buckets values by that height
    private int dfs(TreeNode node, List<List<Integer>> res) {
        if (node == null) return -1; // so a leaf gets height 0

        // height = 1 + max child height
        int height = 1 + Math.max(dfs(node.left, res), dfs(node.right, res));

        // ensure a bucket exists for this height (heights grow contiguously from 0)
        if (height == res.size()) res.add(new ArrayList<>());

        // node is peeled in round == its height
        res.get(height).add(node.val);

        return height;
    }

    public static void main(String[] args) {
        FindLeavesOfBinaryTree sol = new FindLeavesOfBinaryTree();

        // Build:  1
        //        / \
        //       2   3
        //      / \
        //     4   5
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.left.right = new TreeNode(5);

        System.out.println(sol.findLeaves(root)); // [[4, 5, 3], [2], [1]]

        System.out.println(sol.findLeaves(new TreeNode(7))); // [[7]]
    }
}

/* COMPLEXITY: Time O(N), Space O(N) (output + O(H) stack).
   TIPS/GOTCHAS: Return -1 for null so leaves get height 0. The "round number" trick (height
   from the bottom) avoids actually mutating/detaching the tree. */
