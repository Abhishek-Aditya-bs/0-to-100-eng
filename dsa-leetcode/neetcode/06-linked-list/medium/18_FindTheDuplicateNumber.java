/*
Problem 18: Find The Duplicate Number  [Linked List | Medium]
LeetCode: 287 - https://leetcode.com/problems/find-the-duplicate-number/

--- PROBLEM STATEMENT ---
Given an array `nums` of n + 1 integers where each integer is in the range [1, n] inclusive,
there is exactly one repeated number (which may appear more than twice). Return this repeated
number. You MUST NOT modify the array (read-only) and you must use only O(1) extra space.
Constraints: 1 <= n <= 1e5; nums.length == n + 1; 1 <= nums[i] <= n; one repeated value.

Example:
  Input:  nums = [1,3,4,2,2]
  Output: 2

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest correct approach is a HashSet: scan the array, and the first value already in the
set is the duplicate. That is O(n) time but O(n) space, violating the O(1)-space requirement.
Alternatively, sort and find adjacent equal values — O(n log n) and it mutates the array, which
is also disallowed.

--- OPTIMAL (how I'd explain it in an interview) ---
Treat the array as a function f(i) = nums[i], forming a linked list where index i points to
node nums[i]. Since values lie in [1, n] and there are n+1 of them, this "list" must contain a
cycle, and the cycle's entrance is the duplicate value. Apply Floyd's tortoise-and-hare: phase 1
finds a meeting point inside the cycle; phase 2 resets one pointer to the start and advances both
one step at a time — they meet at the cycle entrance, which is the duplicate. O(n) time, O(1) space.
*/

class FindTheDuplicateNumber {

    public int findDuplicate(int[] nums) {
        // Phase 1: find an intersection point inside the cycle.
        int slow = nums[0];
        int fast = nums[0];
        do {
            slow = nums[slow];        // one step
            fast = nums[nums[fast]];  // two steps
        } while (slow != fast);

        // Phase 2: find the entrance to the cycle (= the duplicate value).
        slow = nums[0];
        while (slow != fast) {
            slow = nums[slow];
            fast = nums[fast];
        }
        return slow;
    }

    public static void main(String[] args) {
        FindTheDuplicateNumber sol = new FindTheDuplicateNumber();
        System.out.println(sol.findDuplicate(new int[]{1, 3, 4, 2, 2})); // 2
        System.out.println(sol.findDuplicate(new int[]{3, 1, 3, 4, 2})); // 3
        System.out.println(sol.findDuplicate(new int[]{2, 2, 2, 2, 2})); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1) — array left unmodified.
   TIPS/GOTCHAS: The cycle exists because n+1 indices map into n distinct value-slots (pigeonhole).
   The duplicate is the cycle ENTRANCE, not just any repeated visit; that is why phase 2's reset
   to nums[0] is essential. Works only because all values are valid indices in [1, n]. */
