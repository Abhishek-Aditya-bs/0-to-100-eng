/*
Problem 49: Flip Equivalent Binary Trees  [Trees | Medium]
LeetCode: 951 - https://leetcode.com/problems/flip-equivalent-binary-trees/

--- PROBLEM STATEMENT ---
For a binary tree T, a flip operation chooses any node and swaps its left and right subtrees.
Two binary trees root1 and root2 are flip EQUIVALENT if and only if we can make root1 equal
to root2 after some number of flip operations. Given the roots of two trees, return true if
they are flip equivalent.
Constraints: each tree has [0, 100] nodes; each value is a distinct integer in [0, 99].
Example:
  Input:  root1 = [1,2,3,4,5,6,null,null,null,7,8]
          root2 = [1,3,2,null,6,4,5,null,null,null,null,8,7]
  Output: true   (a sequence of flips makes them identical)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually I could generate every possible flipped variant of root1 by trying flip / no-flip
at each of its internal nodes, then check if any variant exactly equals root2. With up to ~50
internal nodes that's 2^(internal nodes) combinations, so it's exponential time and clearly
infeasible, even though it directly mirrors the definition.

--- OPTIMAL (how I'd explain it in an interview) ---
Recurse comparing the two roots. If both are null they match; if exactly one is null or their
values differ they cannot match. Otherwise they are flip equivalent if EITHER the children
line up directly (left~left and right~right) OR they line up after a flip (left~right and
right~left). I just OR those two recursive cases. Each node is visited once, giving O(n) time
and O(h) recursion-stack space; no enumeration needed because the flip decision is local.
*/

class FlipEquivalentBinaryTrees {
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    public boolean flipEquiv(TreeNode root1, TreeNode root2) {
        if (root1 == null && root2 == null) return true;        // both empty -> equal
        if (root1 == null || root2 == null) return false;       // structure mismatch
        if (root1.val != root2.val) return false;               // value mismatch

        // Case A: no flip here -> children align directly.
        boolean noFlip = flipEquiv(root1.left, root2.left)
                      && flipEquiv(root1.right, root2.right);
        // Case B: flip here -> root1's left matches root2's right and vice versa.
        boolean flip = flipEquiv(root1.left, root2.right)
                    && flipEquiv(root1.right, root2.left);
        return noFlip || flip;
    }

    public static void main(String[] args) {
        FlipEquivalentBinaryTrees s = new FlipEquivalentBinaryTrees();

        // root1: [1,2,3,4,5]
        TreeNode a = new TreeNode(1);
        a.left = new TreeNode(2); a.right = new TreeNode(3);
        a.left.left = new TreeNode(4); a.left.right = new TreeNode(5);
        // root2: same but node 1's children flipped, and node 2's children flipped
        TreeNode b = new TreeNode(1);
        b.left = new TreeNode(3); b.right = new TreeNode(2);
        b.right.left = new TreeNode(5); b.right.right = new TreeNode(4);
        System.out.println("Flip equivalent? " + s.flipEquiv(a, b)); // true

        // Different values -> false
        TreeNode c = new TreeNode(1);
        c.left = new TreeNode(2);
        TreeNode d = new TreeNode(1);
        d.right = new TreeNode(3);
        System.out.println("Flip equivalent? " + s.flipEquiv(c, d)); // false
    }
}

/* COMPLEXITY: Time O(min(n1,n2)), Space O(h) recursion stack.
   TIPS/GOTCHAS: Check value equality BEFORE recursing into children; the answer is the OR of
   the flipped and non-flipped child pairings, not just a strict left==left compare. */
