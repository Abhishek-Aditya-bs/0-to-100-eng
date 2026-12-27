/*
Problem 05: Merge Nodes in Between Zeros  [Linked List | Medium]
LeetCode: 2181 - https://leetcode.com/problems/merge-nodes-in-between-zeros/

--- PROBLEM STATEMENT ---
You are given the head of a linked list which contains a series of integers separated
by 0's. The beginning and end of the list have Node.val == 0. For every two consecutive
0's, merge all the nodes lying in between them into a single node whose value is the sum
of all the merged nodes. The merged list should not contain any 0's. Return the head of
the modified list.

Constraints:
- The number of nodes is in [3, 2*10^5].
- 0 <= Node.val <= 1000
- There are no two consecutive nodes with Node.val == 0.
- The first and last node have Node.val == 0.

Example:
Input:  head = [0,3,1,0,4,5,2,0]
Output: [4,11]
Explanation: 3+1 = 4, and 4+5+2 = 11.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach scans the list collecting block sums into a list/array (summing nodes
between each pair of zeros), then builds a brand new linked list from those sums. That
is O(n) time but uses O(k) extra space for the intermediate sums array plus new nodes.
It's perfectly correct, just not space-optimal.

--- OPTIMAL (how I'd explain it in an interview) ---
Reuse the existing nodes in place with two pointers. Skip the leading zero. Use a
`modify` pointer at the first zero (which we'll overwrite) and an inner pointer that
sums values until it hits the next zero. Write that sum into `modify`, then advance
`modify` to the just-summed node and link it forward. This produces the answer in one
pass with O(1) extra space by repurposing the zero-delimiter nodes as sum holders.
*/

class MergeNodesInBetweenZeros {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public ListNode mergeNodes(ListNode head) {
        // `modify` walks the result chain; start at the first 0 (we'll overwrite it)
        ListNode modify = head, next = head.next;

        while (next != null) {
            if (next.val != 0) {
                // accumulate this block's sum into the current segment
                modify.val += next.val;
            } else {
                // hit a delimiter 0: if there are more nodes, advance to start next segment
                if (next.next != null) {
                    modify = modify.next; // reuse the node after current as the next sum holder
                    modify.val = 0;       // reset before accumulating
                } else {
                    // trailing 0 -> terminate the list here
                    modify.next = null;
                }
            }
            next = next.next;
        }
        return head;
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    static void print(ListNode head) {
        StringBuilder sb = new StringBuilder("[");
        for (ListNode cur = head; cur != null; cur = cur.next) {
            sb.append(cur.val);
            if (cur.next != null) sb.append(", ");
        }
        System.out.println(sb.append("]"));
    }

    public static void main(String[] args) {
        MergeNodesInBetweenZeros sol = new MergeNodesInBetweenZeros();

        print(sol.mergeNodes(build(new int[]{0, 3, 1, 0, 4, 5, 2, 0}))); // expected [4, 11]
        print(sol.mergeNodes(build(new int[]{0, 1, 0, 3, 0, 2, 2, 0}))); // expected [1, 3, 4]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The trailing 0 must terminate the list (set modify.next = null) so the
   leftover original nodes aren't dangling. Reset the sum holder to 0 when starting a block. */
