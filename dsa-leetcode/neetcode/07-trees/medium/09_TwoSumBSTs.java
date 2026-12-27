/*
Problem 09: Two Sum BSTs  [Trees | Medium]
LeetCode: 1214 - https://leetcode.com/problems/two-sum-bsts/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given the roots of two binary search trees, root1 and root2, and an integer target,
return true if and only if there is a node in the first tree and a node in the second
tree whose values sum up to target.

Constraints:
- The number of nodes in each tree is in range [0, 5000].
- -10^9 <= Node.val, target <= 10^9.

Example:
  Input:  root1 = [2,1,4], root2 = [1,0,3], target = 5
            2            1
           / \          / \
          1   4        0   3
  Output: true
  (Node 2 in tree1 and node 3 in tree2 sum to 5.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest approach traverses every node of the first tree, and for each value v, traverses
the entire second tree looking for a node equal to target - v. With M nodes in tree1 and N in
tree2 this is O(M*N) time and O(H1 + H2) stack. It is obviously correct but does redundant full
scans of the second tree for every node of the first.

--- OPTIMAL (how I'd explain it in an interview) ---
The insight is the classic two-sum hashing trick: traverse the first BST once and dump all its
values into a HashSet. Then traverse the second BST once, and for each value v check whether
(target - v) is present in the set; if so, return true immediately. This is O(M + N) time and
O(M) space. (Alternatively, since both are BSTs, an in-order forward iterator on tree1 plus a
reverse iterator on tree2 gives O(1) extra space beyond the call stacks via the two-pointer
technique — worth mentioning as the space-optimal follow-up.)
*/

import java.util.*;

class TwoSumBSTs {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean twoSumBSTs(TreeNode root1, TreeNode root2, int target) {
        // collect all values of the first tree into a set
        Set<Integer> seen = new HashSet<>();
        collect(root1, seen);

        // search the second tree for a complementary value
        return findComplement(root2, target, seen);
    }

    // dump all node values of a tree into the set
    private void collect(TreeNode node, Set<Integer> set) {
        if (node == null) return;
        set.add(node.val);
        collect(node.left, set);
        collect(node.right, set);
    }

    // true if any node here has complement (target - val) present in seen
    private boolean findComplement(TreeNode node, int target, Set<Integer> seen) {
        if (node == null) return false;
        // use long to avoid overflow when subtracting large ints
        long need = (long) target - node.val;
        if (need >= Integer.MIN_VALUE && need <= Integer.MAX_VALUE
                && seen.contains((int) need)) {
            return true;
        }
        return findComplement(node.left, target, seen)
                || findComplement(node.right, target, seen);
    }

    public static void main(String[] args) {
        TwoSumBSTs sol = new TwoSumBSTs();

        // tree1:  2          tree2:  1
        //        / \                / \
        //       1   4              0   3
        TreeNode r1 = new TreeNode(2);
        r1.left = new TreeNode(1);
        r1.right = new TreeNode(4);

        TreeNode r2 = new TreeNode(1);
        r2.left = new TreeNode(0);
        r2.right = new TreeNode(3);

        System.out.println(sol.twoSumBSTs(r1, r2, 5)); // true  (2 + 3)
        System.out.println(sol.twoSumBSTs(r1, r2, 9)); // false (max 4 + 3 = 7)
    }
}

/* COMPLEXITY: Time O(M + N), Space O(M) for the hash set.
   TIPS/GOTCHAS: The BST property isn't strictly needed for the hashing solution — any binary
   trees would work. Use long for target - val to dodge int overflow at the 1e9 bounds. */
