/*
Problem 33: Find Duplicate Subtrees  [Trees | Medium]
LeetCode: 652 - https://leetcode.com/problems/find-duplicate-subtrees/

--- PROBLEM STATEMENT ---
Given the root of a binary tree, return all duplicate subtrees. For each kind of
duplicate subtree, you only need to return the root node of any ONE of them. Two
subtrees are duplicate if and only if they have the same structure with the same
node values.

Constraints:
- The number of nodes is in the range [1, 10^4].
- -200 <= Node.val <= 200.

Example:
  Input:  root = [1,2,3,4,null,2,4,null,null,4]
  Output: [[2,4],[4]]
  (The subtree "4" appears multiple times, and the subtree "2->4" appears twice.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every pair of nodes, run a structural equality check between their subtrees to see
if they are identical. Comparing two subtrees is O(n) and there are O(n^2) pairs, giving
O(n^3) in the worst case (or O(n^2) per node with careful bookkeeping). This is far too
slow for 10^4 nodes and also needs care to avoid reporting the same duplicate kind more
than once. Space is O(n) for recursion.

--- OPTIMAL (how I'd explain it in an interview) ---
Serialize each subtree into a unique string via post-order (e.g. "left,right,val", using
a sentinel like "#" for null). Two subtrees are identical iff their serializations match.
Use a HashMap<String,Integer> counting how many times each serialization appears; the
first time a count reaches exactly 2 we add that node to the answer (so each duplicate
kind is reported once). This is O(n) nodes but each serialization can be O(n) long, so
worst-case O(n^2) string work; using integer IDs per unique subtree instead makes it O(n).
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class FindDuplicateSubtrees {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private final Map<String, Integer> seen = new HashMap<>(); // serialization -> count
    private final List<TreeNode> answer = new ArrayList<>();

    public List<TreeNode> findDuplicateSubtrees(TreeNode root) {
        serialize(root);
        return answer;
    }

    // Post-order serialize; returns the canonical string for the subtree rooted at node.
    private String serialize(TreeNode node) {
        if (node == null) return "#"; // sentinel for null

        // Encode left and right first, then the value (post-order) for a unique signature.
        String s = serialize(node.left) + "," + serialize(node.right) + "," + node.val;

        int count = seen.merge(s, 1, Integer::sum); // increment occurrence count
        // Record exactly once, when this kind becomes a duplicate for the first time.
        if (count == 2) answer.add(node);
        return s;
    }

    public static void main(String[] args) {
        FindDuplicateSubtrees sol = new FindDuplicateSubtrees();
        // Build: [1,2,3,4,null,2,4,null,null,4]
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.left.left = new TreeNode(4);
        root.right.left = new TreeNode(2);
        root.right.right = new TreeNode(4);
        root.right.left.left = new TreeNode(4);

        List<TreeNode> dups = sol.findDuplicateSubtrees(root);
        StringBuilder sb = new StringBuilder();
        for (TreeNode n : dups) sb.append(n.val).append(" ");
        // Roots of duplicate kinds: a "2" (the 2->4 subtree) and a "4".
        System.out.println("duplicate roots vals: " + sb.toString().trim());
    }
}

/* COMPLEXITY: Time O(n^2) worst-case from string concatenation (O(n) with integer IDs),
   Space O(n^2)/O(n) for the map. TIPS/GOTCHAS: Use post-order with a null sentinel so
   different shapes never collide; add to the answer only when count hits exactly 2. */
