/*
Problem 04: Palindrome Linked List  [Linked List | Easy]
LeetCode: 234 - https://leetcode.com/problems/palindrome-linked-list/

--- PROBLEM STATEMENT ---
Given the head of a singly linked list, return true if it is a palindrome (reads the same
forwards and backwards), otherwise false.
Constraints: number of nodes is in [1, 10^5]; 0 <= Node.val <= 9.
Example:
  Input:  head = [1,2,2,1]
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to copy all node values into an array (or ArrayList) during one pass,
then use two indices from the front and back moving toward the center and compare values.
If any pair differs it is not a palindrome. This is O(n) time but O(n) extra space for the
array, which the optimal version avoids.

--- OPTIMAL (how I'd explain it in an interview) ---
Find the middle with slow/fast pointers, reverse the second half of the list in place,
then walk one pointer from the head and another from the reversed second-half head,
comparing values until the second half is exhausted. If all comparisons match it is a
palindrome. This is O(n) time and O(1) extra space. (Optionally restore the list by
re-reversing the second half.)
*/

class PalindromeLinkedList {
    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public boolean isPalindrome(ListNode head) {
        // 1) Find the middle: when fast hits the end, slow is at the midpoint.
        ListNode slow = head, fast = head;
        while (fast != null && fast.next != null) {
            slow = slow.next;
            fast = fast.next.next;
        }
        // 2) Reverse the second half starting at slow.
        ListNode prev = null;
        while (slow != null) {
            ListNode next = slow.next;
            slow.next = prev;
            prev = slow;
            slow = next;
        }
        // 3) Compare first half (head) with reversed second half (prev).
        ListNode left = head, right = prev;
        while (right != null) {        // second half is the shorter/equal side
            if (left.val != right.val) return false; // mismatch -> not a palindrome
            left = left.next;
            right = right.next;
        }
        return true;
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    public static void main(String[] args) {
        PalindromeLinkedList sol = new PalindromeLinkedList();
        System.out.println(sol.isPalindrome(build(new int[]{1,2,2,1}))); // true
        System.out.println(sol.isPalindrome(build(new int[]{1,2,3,2,1}))); // true (odd length)
        System.out.println(sol.isPalindrome(build(new int[]{1,2})));       // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: For odd-length lists slow lands on the
   exact middle node, which becomes the boundary of the reversed half; comparing only while
   right != null handles both odd and even lengths cleanly. Mention you can restore the
   list by re-reversing if the input must stay intact. */
