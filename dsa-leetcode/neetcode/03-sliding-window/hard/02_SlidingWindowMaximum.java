/*
Problem 02: Sliding Window Maximum  [Sliding Window | Hard]
LeetCode: 239 - https://leetcode.com/problems/sliding-window-maximum/

--- PROBLEM STATEMENT ---
You are given an array of integers nums and a window size k. The window slides from the
very left of the array to the very right by one position at a time; you can only see the
k numbers inside the window. Return an array of the maximum value in each window position.
Constraints:
  - 1 <= nums.length <= 10^5
  - -10^4 <= nums[i] <= 10^4
  - 1 <= k <= nums.length
Example:
  Input:  nums = [1,3,-1,-3,5,3,6,7], k = 3
  Output: [3,3,5,5,6,7]
  (windows: [1,3,-1]->3, [3,-1,-3]->3, [-1,-3,5]->5, [-3,5,3]->5, [5,3,6]->6, [3,6,7]->7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each of the (n - k + 1) window positions, scan all k elements inside and take the
maximum. This directly produces the answer but recomputes overlapping work for every
slide. The time is O(n * k), which degrades to O(n^2) when k is large, too slow for
n up to 10^5. Space is O(1) beyond the output array.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a monotonic decreasing deque holding array indices, where the front always holds the
index of the current window's maximum. Before adding a new index, pop from the back every
element whose value is smaller (they can never be the max while the new larger element is
present). Pop from the front any index that has slid out of the window (index <= i - k).
Once we have processed at least k elements, the front of the deque is the window max.
Each index is pushed and popped at most once, giving O(n) time and O(k) space.
*/

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

class SlidingWindowMaximum {

    public int[] maxSlidingWindow(int[] nums, int k) {
        int n = nums.length;
        int[] result = new int[n - k + 1];
        Deque<Integer> dq = new ArrayDeque<>(); // stores indices, values decreasing front->back

        for (int i = 0; i < n; i++) {
            // drop indices that have fallen out of the window on the left
            if (!dq.isEmpty() && dq.peekFirst() <= i - k) {
                dq.pollFirst();
            }
            // maintain decreasing order: remove smaller values from the back
            while (!dq.isEmpty() && nums[dq.peekLast()] < nums[i]) {
                dq.pollLast();
            }
            dq.offerLast(i);                       // add current index
            // once the first full window is formed, the front holds its max
            if (i >= k - 1) {
                result[i - k + 1] = nums[dq.peekFirst()];
            }
        }
        return result;
    }

    public static void main(String[] args) {
        SlidingWindowMaximum sol = new SlidingWindowMaximum();
        System.out.println(Arrays.toString(sol.maxSlidingWindow(new int[]{1,3,-1,-3,5,3,6,7}, 3))); // [3,3,5,5,6,7]
        System.out.println(Arrays.toString(sol.maxSlidingWindow(new int[]{9,11}, 2)));               // [11]
    }
}

/* COMPLEXITY: Time O(n), Space O(k) for the deque.
   TIPS/GOTCHAS: Deque stores INDICES not values so we can detect out-of-window front;
   evict the stale front before reading the max. */
