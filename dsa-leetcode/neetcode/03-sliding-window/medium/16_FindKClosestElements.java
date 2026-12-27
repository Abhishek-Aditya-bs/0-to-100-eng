/*
Problem 16: Find K Closest Elements  [Sliding Window | Medium]
LeetCode: 658 - https://leetcode.com/problems/find-k-closest-elements/

--- PROBLEM STATEMENT ---
Given a sorted integer array arr, two integers k and x, return the k closest integers to
x in the array. The result should be sorted in ascending order. An integer a is closer
to x than an integer b if |a - x| < |b - x|, or |a - x| == |b - x| and a < b.

Constraints: 1 <= k <= arr.length; 1 <= arr.length <= 1e4; arr is sorted ascending;
-1e4 <= arr[i], x <= 1e4.

Example:
  Input:  arr = [1,2,3,4,5], k = 4, x = 3
  Output: [1,2,3,4]
  Explanation: 1,2,3,4 are the 4 closest to 3; among ties, smaller value wins.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compute |arr[i] - x| for every element, sort by that distance (breaking ties by value),
take the first k, then re-sort those k by value. This is O(n log n) time, O(n) space.
It works but ignores that arr is already sorted, so it's more work than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
The k closest elements form a CONTIGUOUS window in the sorted array. So we just need the
window's left boundary. Binary search over the candidate left index in [0, n-k]: compare
the element just outside the left edge (arr[mid]) with the element at the right edge
(arr[mid+k]). If x - arr[mid] > arr[mid+k] - x, the left element is farther, so move the
window right (lo = mid+1); otherwise move left (hi = mid). The loop converges on the best
left index. Then return arr[left .. left+k-1]. O(log(n-k) + k) time.
*/

import java.util.ArrayList;
import java.util.List;

class FindKClosestElements {

    public List<Integer> findClosestElements(int[] arr, int k, int x) {
        int lo = 0, hi = arr.length - k;   // window left index lives in [0, n-k]
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            // compare distances of the two window edges to decide which side to keep
            // arr[mid] is the left edge candidate; arr[mid + k] is just past the right edge
            if (x - arr[mid] > arr[mid + k] - x) {
                lo = mid + 1;              // left edge too far -> shift window right
            } else {
                hi = mid;                  // right side is farther (or tie) -> shift left
            }
        }
        List<Integer> result = new ArrayList<>(k);
        for (int i = lo; i < lo + k; i++) result.add(arr[i]); // contiguous window, already sorted
        return result;
    }

    public static void main(String[] args) {
        FindKClosestElements s = new FindKClosestElements();
        System.out.println(s.findClosestElements(new int[]{1, 2, 3, 4, 5}, 4, 3)); // [1, 2, 3, 4]
        System.out.println(s.findClosestElements(new int[]{1, 2, 3, 4, 5}, 4, -1)); // [1, 2, 3, 4]
    }
}

/* COMPLEXITY: Time O(log(n-k) + k), Space O(k) for output (O(1) extra).
   TIPS/GOTCHAS: Binary-search the LEFT boundary, not the value x. The comparison x-arr[mid] > arr[mid+k]-x correctly handles the tie rule (prefer smaller value) by using strict >. Result is already sorted since the window is contiguous. */
