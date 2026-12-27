/*
Problem 59: Smallest String Starting From Leaf  [Trees | Medium]
LeetCode: 988 - https://leetcode.com/problems/smallest-string-starting-from-leaf/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree where each node has a value in the range [0, 25]
representing the letters 'a' to 'z'. Find the lexicographically smallest string that
starts at a LEAF of this tree and ends at the ROOT. (As a reminder, any shorter prefix
of a string is lexicographically smaller if it is a prefix of a longer string.)
Constraints: nodes in [1, 8500]; 0 <= Node.val <= 25.

Example:
  Input: root = [0,1,2,3,4,3,4]   (0='a',1='b',2='c',3='d',4='e')
  Output: "dba"
  (Leaf-to-root strings include "dba","eba","dca","eca"; smallest is "dba".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every root-to-leaf path, build the root-to-leaf string, reverse it to make it
leaf-to-root, collect all such strings into a list, then sort or scan for the minimum.
This is correct but you materialize every full string and compare whole strings; with up
to thousands of leaves and long paths this wastes time and memory, and string reversal
plus sorting adds overhead. The comparison can also be subtle when one string is a prefix
of another.

--- OPTIMAL (how I'd explain it in an interview) ---
DFS while building the current path as characters prepended (since the string is read
leaf-to-root, the current node's letter goes at the FRONT). At each leaf, form the
candidate string and keep the lexicographically smallest seen so far. Using a StringBuilder
with insert(0, ...) or building a path and reversing at leaves both work; comparing only at
leaves with String.compareTo handles the prefix rule correctly. O(n * L) where L is path
length, with O(h) recursion space.
*/

class SmallestStringStartingFromLeaf {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    private String smallest = null;

    public String smallestFromLeaf(TreeNode root) {
        smallest = null;
        dfs(root, new StringBuilder());
        return smallest;
    }

    // path holds the characters from root down to the current node (root at index 0)
    private void dfs(TreeNode node, StringBuilder path) {
        if (node == null) return;

        path.append((char) ('a' + node.val));     // extend path with current letter

        if (node.left == null && node.right == null) {
            // leaf reached: the leaf-to-root string is the reversed path
            String candidate = path.reverse().toString();
            path.reverse();                        // restore path for backtracking
            if (smallest == null || candidate.compareTo(smallest) < 0) {
                smallest = candidate;              // keep lexicographically smallest
            }
        } else {
            dfs(node.left, path);
            dfs(node.right, path);
        }

        path.deleteCharAt(path.length() - 1);      // backtrack: remove current letter
    }

    public static void main(String[] args) {
        SmallestStringStartingFromLeaf sol = new SmallestStringStartingFromLeaf();
        // Build: [0,1,2,3,4,3,4]
        TreeNode root = new TreeNode(0);
        root.left = new TreeNode(1);
        root.right = new TreeNode(2);
        root.left.left = new TreeNode(3);
        root.left.right = new TreeNode(4);
        root.right.left = new TreeNode(3);
        root.right.right = new TreeNode(4);
        System.out.println("Smallest leaf-to-root string: " + sol.smallestFromLeaf(root)); // "dba"
    }
}

/* COMPLEXITY: Time O(n * L) for comparisons (L = max path length), Space O(h) recursion.
   TIPS/GOTCHAS: String is read leaf-to-root, so reverse the root-to-leaf path; backtrack the StringBuilder after each branch. */
