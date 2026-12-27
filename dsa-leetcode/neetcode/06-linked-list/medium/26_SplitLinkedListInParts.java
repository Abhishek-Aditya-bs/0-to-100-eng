/*
Problem 26: Split Linked List in Parts  [Linked List | Medium]
LeetCode: 725 - https://leetcode.com/problems/split-linked-list-in-parts/

--- PROBLEM STATEMENT ---
Given the head of a singly linked list and an integer k, split the list into k
consecutive parts. Each part's size must differ by at most 1, and earlier parts must
have a size >= later parts. Some parts may be null (empty) if there aren't enough
nodes. Return an array of the k part-heads in order.
Constraints: list size in [0, 1000]; 0 <= Node.val <= 1000; 1 <= k <= 50.

Example:
  Input:  head = [1,2,3], k = 5
  Output: [[1],[2],[3],[],[]]
  Input:  head = [1,2,3,4,5,6,7,8,9,10], k = 3
  Output: [[1,2,3,4],[5,6,7],[8,9,10]]   (sizes 4,3,3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Copy all node values into a list, compute the part sizes, and rebuild k brand-new
linked lists by slicing the value list. This works in O(n) time but allocates O(n)
extra storage plus all-new nodes, which is unnecessary since we can just cut the
existing list at the right boundaries.

--- OPTIMAL (how I'd explain it in an interview) ---
Count the total length n. Each part gets base = n / k nodes, and the first
(n % k) parts get one extra node. Walk the list once, carving out each part by
advancing the computed number of steps, then severing the link (set the boundary
node's next to null) and moving on. Parts beyond the available nodes stay null.
O(n) time, O(k) space for the output array (O(1) auxiliary beyond the result).
*/

class SplitLinkedListInParts {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int v) { val = v; }
    }

    public ListNode[] splitListToParts(ListNode head, int k) {
        // 1) total length
        int n = 0;
        for (ListNode c = head; c != null; c = c.next) n++;

        int base = n / k;      // minimum size of each part
        int extra = n % k;     // first 'extra' parts get one more node

        ListNode[] res = new ListNode[k];
        ListNode curr = head;
        for (int i = 0; i < k && curr != null; i++) {
            res[i] = curr;                              // head of part i
            int partSize = base + (i < extra ? 1 : 0);  // bigger parts come first
            // advance to the last node of this part
            for (int j = 0; j < partSize - 1; j++) curr = curr.next;
            ListNode next = curr.next;                  // start of the next part
            curr.next = null;                           // sever this part
            curr = next;
        }
        return res; // remaining entries stay null (already default)
    }

    // ---- test helpers ----
    static ListNode build(int[] a) {
        ListNode d = new ListNode(0), c = d;
        for (int v : a) { c.next = new ListNode(v); c = c.next; }
        return d.next;
    }
    static String toStr(ListNode h) {
        StringBuilder sb = new StringBuilder("[");
        while (h != null) { sb.append(h.val); if (h.next != null) sb.append(","); h = h.next; }
        return sb.append("]").toString();
    }
    static String partsStr(ListNode[] parts) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < parts.length; i++) {
            sb.append(toStr(parts[i]));
            if (i < parts.length - 1) sb.append(",");
        }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        SplitLinkedListInParts sol = new SplitLinkedListInParts();
        System.out.println(partsStr(sol.splitListToParts(build(new int[]{1,2,3}), 5)));
        // [[1],[2],[3],[],[]]
        System.out.println(partsStr(sol.splitListToParts(build(new int[]{1,2,3,4,5,6,7,8,9,10}), 3)));
        // [[1,2,3,4],[5,6,7],[8,9,10]]
    }
}

/* COMPLEXITY: Time O(n + k), Space O(k) for the output array.
   TIPS/GOTCHAS: First (n % k) parts get the extra node, so larger parts lead. Always
   sever curr.next = null at each boundary or the parts stay chained together. */
