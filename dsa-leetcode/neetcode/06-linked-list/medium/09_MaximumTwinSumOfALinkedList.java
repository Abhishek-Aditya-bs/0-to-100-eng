/*
Problem 09: Maximum Twin Sum Of A Linked List  [Linked List | Medium]
LeetCode: 2130 - https://leetcode.com/problems/maximum-twin-sum-of-a-linked-list/

--- PROBLEM STATEMENT ---
In a linked list of size n (n is even), the ith node (0-indexed) is the twin of the
(n-1-i)th node, for 0 <= i < n/2. The twin sum is the sum of a node and its twin.
Given the head of a linked list with even length, return the maximum twin sum.

Constraints:
- The number of nodes is in [2, 10^5] and is even.
- 1 <= Node.val <= 10^5

Example:
Input:  head = [5,4,2,1]
Output: 6
Explanation: twins are (5,1)->6 and (4,2)->6; max = 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach copies all node values into an array, then uses two
pointers from both ends moving inward, summing arr[i] + arr[n-1-i] and tracking the max.
That's O(n) time but O(n) extra space for the array. Simple and reliable, just not
optimal on space.

--- OPTIMAL (how I'd explain it in an interview) ---
To use O(1) space, find the middle with slow/fast pointers, reverse the second half in
place, then walk the first half and the reversed second half together. Each pair
(firstHalf node, reversed-secondHalf node) is exactly a twin pair, so sum them and track
the maximum. This is O(n) time, O(1) space (mutating the list - acceptable since we only
need the answer).
*/

class MaximumTwinSumOfALinkedList {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public int pairSum(ListNode head) {
        // Step 1: find the middle (slow lands at start of second half)
        ListNode slow = head, fast = head;
        while (fast != null && fast.next != null) {
            slow = slow.next;
            fast = fast.next.next;
        }

        // Step 2: reverse the second half starting at slow
        ListNode prev = null;
        while (slow != null) {
            ListNode tmp = slow.next;
            slow.next = prev;
            prev = slow;
            slow = tmp;
        }
        // `prev` now heads the reversed second half

        // Step 3: walk first half and reversed second half in lockstep -> twin pairs
        int max = 0;
        ListNode first = head, second = prev;
        while (second != null) {
            max = Math.max(max, first.val + second.val);
            first = first.next;
            second = second.next;
        }
        return max;
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    public static void main(String[] args) {
        MaximumTwinSumOfALinkedList sol = new MaximumTwinSumOfALinkedList();

        System.out.println(sol.pairSum(build(new int[]{5, 4, 2, 1})));    // expected 6
        System.out.println(sol.pairSum(build(new int[]{4, 2, 2, 3})));    // expected 7
        System.out.println(sol.pairSum(build(new int[]{1, 100000})));     // expected 100001
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: With even length, slow ends exactly at the first node of the second half,
   so the two halves are equal size and the twin pairing lines up perfectly. */
