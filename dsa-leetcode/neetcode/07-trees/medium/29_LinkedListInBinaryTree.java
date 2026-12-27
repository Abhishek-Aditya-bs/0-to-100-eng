/*
Problem 29: Linked List in Binary Tree  [Trees | Medium]
LeetCode: 1367 - https://leetcode.com/problems/linked-list-in-binary-tree/

--- PROBLEM STATEMENT ---
Given a binary tree root and the head of a linked list, return true if all the elements
in the linked list, starting from the head, correspond to some DOWNWARD path in the
binary tree, otherwise false. A downward path means connected nodes going from some node
toward its descendants (parent -> child each step); it does not have to start at the root
or end at a leaf.
Constraints: list length [1, 100]; tree nodes [1, 2500]; values 1..100.
Example:
  Input: head = [4,2,8], root = [1,4,4,null,2,2,null,1,null,6,8,null,null,null,null,1,3]
  Output: true   (the path 4 -> 2 -> 8 exists going downward in the tree)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The natural approach is already close to optimal: for each tree node, attempt to match
the list starting there by walking downward. The "brute" framing is that we try every
tree node as a potential start (O(n) starts) and each match attempt walks up to the list
length L down one branch, but a node can branch, so the match can fork. Worst case is
roughly O(n * min(L, height) * 2^?) but practically O(n * L). It's correct; the concern
is redundant re-checks; advanced solutions use KMP on the list to bound it tighter.

--- OPTIMAL (how I'd explain it in an interview) ---
Two nested recursions. The outer one (isSubPath) tries to START a match at the current
tree node, and if that fails, recurses into left and right children to try starting
elsewhere. The inner one (dfs) checks whether the list, beginning at a given list node,
matches a downward path beginning at a given tree node: values must match, then at least
one of the tree node's two children must continue the match. This is O(n * L) worst case
and easy to reason about; the KMP variant reduces it to O(n + L) but is rarely needed.
*/

class LinkedListInBinaryTree {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int val) { this.val = val; }
    }

    public boolean isSubPath(ListNode head, TreeNode root) {
        if (root == null) return false;
        // Try to match starting here, or anywhere in left/right subtrees
        return dfs(head, root) || isSubPath(head, root.left) || isSubPath(head, root.right);
    }

    // Does the list (from `list`) match a downward path starting at tree node `node`?
    private boolean dfs(ListNode list, TreeNode node) {
        if (list == null) return true;          // consumed entire list => matched
        if (node == null) return false;         // ran out of tree before list ended
        if (node.val != list.val) return false; // value mismatch at this step
        // Continue down either child
        return dfs(list.next, node.left) || dfs(list.next, node.right);
    }

    public static void main(String[] args) {
        LinkedListInBinaryTree sol = new LinkedListInBinaryTree();

        // List 4 -> 2 -> 8
        ListNode head = new ListNode(4);
        head.next = new ListNode(2);
        head.next.next = new ListNode(8);

        // Build tree containing downward path 4 -> 2 -> 8
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(4);
        root.right = new TreeNode(4);
        root.left.right = new TreeNode(2);
        root.right.left = new TreeNode(2);
        root.left.right.left = new TreeNode(1);
        root.left.right.right = new TreeNode(6);
        root.right.left.left = new TreeNode(8); // 4(left) -> 2 -> 8 path

        System.out.println(sol.isSubPath(head, root)); // true

        // A list that does not exist as a path
        ListNode noMatch = new ListNode(1);
        noMatch.next = new ListNode(8);
        noMatch.next.next = new ListNode(99);
        System.out.println(sol.isSubPath(noMatch, root)); // false
    }
}

/* COMPLEXITY: Time O(n * L) worst case (n tree nodes, L list length), Space O(h) stack.
   TIPS/GOTCHAS: Keep the "start anywhere" recursion separate from the "match downward"
   recursion. Base cases: list null = success, tree null = failure (check order matters). */
