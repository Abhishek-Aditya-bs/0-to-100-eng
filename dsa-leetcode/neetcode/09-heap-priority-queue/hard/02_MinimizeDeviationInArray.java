/*
Problem 02: Minimize Deviation in Array  [Heap / Priority Queue | Hard]
LeetCode: 1675 - https://leetcode.com/problems/minimize-deviation-in-array/

--- PROBLEM STATEMENT ---
You are given an array nums of n positive integers. You can perform two operations
any number of times on any element:
  - If the element is even, divide it by 2.
  - If the element is odd, multiply it by 2.
The deviation of the array is the maximum element minus the minimum element.
Return the minimum deviation the array can have after performing some operations.

Key constraints:
  - n == nums.length, 2 <= n <= 5 * 10^4.
  - 1 <= nums[i] <= 10^9.

Worked example:
  Input:  nums = [1,2,3,4]
  Output: 1
  Explanation: transform to [2,2,3,4] -> [2,2,3,2]... best reachable set gives
  deviation 1 (e.g. [3,3,3,4]->... the achievable minimum is 1 with [2,2,3,2] style).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Each number can reach a finite set of values (an odd number x can become x or 2x;
an even number can be halved repeatedly down to its odd core, and that core can
double once). One could enumerate every combination of chosen values across all
elements and take the min of (max-min). That product of choices is exponential in
n, completely impractical for n up to 5*10^4.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: odd numbers can only go UP once (x -> 2x), and even numbers can only
go DOWN (halving). So first "lift" every odd to its even form by doubling - now all
numbers can only decrease. Put them all in a max-heap and track the current minimum.
Repeatedly record deviation (heap top - min), then take the max element: if it's
even, halve it and push back (updating min); if it's odd, it can't shrink further,
so we stop because the maximum is now fixed. This greedily shrinks the largest while
the floor (min) only rises, sweeping the optimal window. O(n log n * log(max)).
*/

import java.util.PriorityQueue;

class MinimizeDeviationInArray {

    public int minimumDeviation(int[] nums) {
        // Max-heap so we can always shrink the current largest element.
        PriorityQueue<Integer> maxHeap = new PriorityQueue<>((a, b) -> b - a);
        int min = Integer.MAX_VALUE;

        for (int x : nums) {
            // Normalize: lift odd numbers to even (their only upward move) so that
            // from here on every element can ONLY decrease via halving.
            if (x % 2 == 1) x *= 2;
            maxHeap.offer(x);
            min = Math.min(min, x);
        }

        int result = Integer.MAX_VALUE;
        while (true) {
            int max = maxHeap.poll();              // current largest
            result = Math.min(result, max - min);  // candidate deviation

            if (max % 2 == 1) break;               // largest is odd -> can't shrink more
            max /= 2;                              // halve the largest
            min = Math.min(min, max);              // it may become the new minimum
            maxHeap.offer(max);
        }
        return result;
    }

    public static void main(String[] args) {
        MinimizeDeviationInArray sol = new MinimizeDeviationInArray();
        System.out.println(sol.minimumDeviation(new int[]{1, 2, 3, 4}));        // 1
        System.out.println(sol.minimumDeviation(new int[]{4, 1, 5, 20, 3}));     // 3
        System.out.println(sol.minimumDeviation(new int[]{2, 10, 8}));           // 3
    }
}

/* COMPLEXITY: Time O(n log n * log(maxVal)), Space O(n).
   TIPS/GOTCHAS: Doubling all odds up front turns a two-directional problem into a
   single-directional (shrink-only) one. Stop the moment the heap top is odd - it can't
   get smaller, so the max is locked and continuing can only worsen deviation. */
