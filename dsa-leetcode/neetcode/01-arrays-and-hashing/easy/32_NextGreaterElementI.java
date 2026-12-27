/*
Problem 32: Next Greater Element I  [Arrays & Hashing | Easy]
LeetCode: 496 - https://leetcode.com/problems/next-greater-element-i/

--- PROBLEM STATEMENT ---
The next greater element of some element x in an array is the first greater element
that is to the right of x in the same array. You are given two distinct 0-indexed
integer arrays nums1 and nums2, where nums1 is a subset of nums2. For each
0 <= i < nums1.length, find the index j such that nums1[i] == nums2[j] and determine
the next greater element of nums2[j] in nums2. If there is no next greater element,
the answer for that query is -1. Return an array ans of length nums1.length such
that ans[i] is the next greater element described above.

Constraints:
- 1 <= nums1.length <= nums2.length <= 1000
- 0 <= nums1[i], nums2[i] <= 10^4
- All integers in nums1 and nums2 are unique.
- All integers of nums1 also appear in nums2.

Example:
  Input:  nums1 = [4,1,2], nums2 = [1,3,4,2]
  Output: [-1,3,-1]
  (4 has no greater to its right -> -1; 1's next greater is 3; 2 has none -> -1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each value in nums1 I find its position in nums2, then scan rightward looking
for the first larger value. Finding the position is O(n) and the rightward scan is
O(n), repeated for every query, so it's O(nums1.length * nums2.length) in the worst
case. It's straightforward and fine for n=1000, but it recomputes next-greater
relationships that are shared across queries.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is a monotonic decreasing stack: precompute the next greater element
for EVERY value in nums2 in one pass. I push values; when the current value exceeds
the stack top, that current value is the answer for the popped element, which I
store in a map. Anything left on the stack has no greater element. Then I answer each
nums1 query in O(1) via the map. Total O(n + m) time.
*/

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

class NextGreaterElementI {
    public int[] nextGreaterElement(int[] nums1, int[] nums2) {
        // value -> its next greater element in nums2 (values are unique).
        Map<Integer, Integer> nextGreater = new HashMap<>();
        // Monotonic stack holding values still waiting for a greater element.
        Deque<Integer> stack = new ArrayDeque<>();

        for (int num : nums2) {
            // Current num is the "next greater" for any smaller value on the stack.
            while (!stack.isEmpty() && num > stack.peek()) {
                nextGreater.put(stack.pop(), num);
            }
            stack.push(num); // num itself now waits for its own next greater
        }
        // Whatever remains never found a greater element -> default -1 below.

        int[] ans = new int[nums1.length];
        for (int i = 0; i < nums1.length; i++) {
            // Look up the precomputed answer; -1 if none was recorded.
            ans[i] = nextGreater.getOrDefault(nums1[i], -1);
        }
        return ans;
    }

    public static void main(String[] args) {
        NextGreaterElementI sol = new NextGreaterElementI();
        System.out.println(java.util.Arrays.toString(
                sol.nextGreaterElement(new int[]{4,1,2}, new int[]{1,3,4,2}))); // [-1, 3, -1]
        System.out.println(java.util.Arrays.toString(
                sol.nextGreaterElement(new int[]{2,4}, new int[]{1,2,3,4})));   // [3, -1]
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n) for the map and stack.
   TIPS/GOTCHAS: Use a monotonic DECREASING stack; each element is pushed and popped at most once,
   so the inner while loop is amortized O(1). Values not in the map default to -1. */
