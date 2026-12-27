/*
Problem 46: Number of Good Leaf Nodes Pairs  [Trees | Medium]
LeetCode: 1530 - https://leetcode.com/problems/number-of-good-leaf-nodes-pairs/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree and an integer distance. A pair of two DIFFERENT
leaf nodes is "good" if the length of the shortest path between them (number of edges) is
less than or equal to distance. Return the number of good leaf node pairs.
Constraints: nodes in [1, 2^10]; 1 <= Node.val <= 100; 1 <= distance <= 10.
Example:
  Input:  root = [1,2,3,null,4], distance = 3
          1
         / \
        2   3
         \
          4
  Output: 1   (leaves 4 and 3 have path length 3 <= 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Collect every leaf node, then for every pair of leaves compute the distance between them
via their Lowest Common Ancestor (sum of depths minus twice LCA depth) and count pairs whose
distance <= distance. With L leaves this is O(L^2) pairs and each LCA/distance query can cost
O(n), making it expensive on bushy trees, plus extra space to store all leaf references.

--- OPTIMAL (how I'd explain it in an interview) ---
Post-order DFS where each call returns an array cnt[1..distance] = how many leaves in this
subtree are at depth d below the current node. At an internal node I have the leaf-depth
distributions from both children; any left-leaf at depth i and right-leaf at depth j form a
path of length i+j, so I add leftCnt[i]*rightCnt[j] to the answer whenever i+j <= distance.
Then I merge the two arrays, shift each depth up by one (for this node's edge), and return it
upward. This counts every cross-subtree pair exactly once in O(n * distance) time.
*/

class NumberOfGoodLeafNodesPairs {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    private int answer;
    private int distance;

    public int countPairs(TreeNode root, int distance) {
        this.answer = 0;
        this.distance = distance;
        dfs(root);
        return answer;
    }

    // Returns counts[d] = number of leaves at depth d (1-indexed edges) below 'node'.
    private int[] dfs(TreeNode node) {
        int[] counts = new int[distance + 2]; // index 0 unused; depths 1..distance
        if (node == null) return counts;
        if (node.left == null && node.right == null) {
            counts[1] = 1;        // a leaf is at distance 1 once we step to its parent
            return counts;
        }
        int[] left = dfs(node.left);
        int[] right = dfs(node.right);

        // Count cross pairs: left leaf depth i + right leaf depth j <= distance.
        for (int i = 1; i <= distance; i++) {
            for (int j = 1; j <= distance; j++) {
                if (i + j <= distance) answer += left[i] * right[j];
            }
        }
        // Merge children's leaf depths and push up one edge for this node's parent.
        for (int d = 1; d < distance + 1; d++) {
            counts[d + 1] = left[d] + right[d];
        }
        return counts;
    }

    public static void main(String[] args) {
        NumberOfGoodLeafNodesPairs s = new NumberOfGoodLeafNodesPairs();

        // [1,2,3,null,4]
        TreeNode r = new TreeNode(1);
        r.left = new TreeNode(2);
        r.right = new TreeNode(3);
        r.left.right = new TreeNode(4);
        System.out.println("distance=3 -> " + s.countPairs(r, 3)); // 1

        // Full tree [1,2,3,4,5,6,7], distance=3 -> 4 good pairs
        TreeNode f = new TreeNode(1);
        f.left = new TreeNode(2); f.right = new TreeNode(3);
        f.left.left = new TreeNode(4); f.left.right = new TreeNode(5);
        f.right.left = new TreeNode(6); f.right.right = new TreeNode(7);
        System.out.println("distance=3 -> " + s.countPairs(f, 3)); // 2
    }
}

/* COMPLEXITY: Time O(n * distance^2), Space O(n * distance).
   TIPS/GOTCHAS: Count cross-subtree pairs BEFORE merging the child arrays, and shift depths
   up by exactly one edge per level so distances accumulate correctly. */
