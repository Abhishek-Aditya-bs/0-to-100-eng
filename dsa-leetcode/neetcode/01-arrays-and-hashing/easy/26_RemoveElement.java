/*
Problem 26: Remove Element  [Arrays & Hashing | Easy]
LeetCode: 27 - https://leetcode.com/problems/remove-element/

--- PROBLEM STATEMENT ---
Given an integer array `nums` and an integer `val`, remove all occurrences of `val` in
`nums` IN-PLACE. The order of the remaining elements may change. Return k, the number of
elements that are not equal to val; the first k elements of nums must hold those values
(elements beyond index k don't matter).

Constraints:
  - 0 <= nums.length <= 100
  - 0 <= nums[i] <= 50
  - 0 <= val <= 100

Example:
  Input:  nums = [3, 2, 2, 3], val = 3
  Output: 2, with nums starting [2, 2, ...]
  Explanation: Two elements are not equal to 3, so k = 2 and the first two slots hold the
  two 2's. The remaining positions are ignored.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach builds a new list (or array) containing only the elements that aren't
equal to val, then copies them back into nums and returns the count. That's clean but
uses O(n) auxiliary space, which the problem explicitly wants us to avoid since the edit
is supposed to be in-place. Time is O(n) but the extra allocation is the drawback.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is a two-pointer overwrite: keep a write index k that marks where the
next "kept" element goes. I scan with a read pointer over every element; whenever the
current value is NOT equal to val, I copy it to nums[k] and advance k. Values equal to
val are simply skipped (never written), so they get overwritten or left behind. At the
end k is exactly the count of kept elements. This is O(n) time and O(1) extra space.
*/

import java.util.Arrays;

class RemoveElement {

    public int removeElement(int[] nums, int val) {
        int k = 0; // write pointer: next slot for a value we want to keep

        for (int num : nums) {        // read pointer scans every element
            if (num != val) {         // keep only values different from val
                nums[k] = num;        // overwrite the slot at the write pointer
                k++;                  // advance so the next kept value lands after it
            }
        }

        return k; // number of elements not equal to val, packed into nums[0..k-1]
    }

    public static void main(String[] args) {
        RemoveElement s = new RemoveElement();

        int[] a = {3, 2, 2, 3};
        int k1 = s.removeElement(a, 3);
        System.out.println(k1 + " " + Arrays.toString(Arrays.copyOf(a, k1))); // 2 [2, 2]

        int[] b = {0, 1, 2, 2, 3, 0, 4, 2};
        int k2 = s.removeElement(b, 2);
        System.out.println(k2 + " " + Arrays.toString(Arrays.copyOf(b, k2))); // 5 [0, 1, 3, 0, 4]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Return k (the count), not the array;
   elements past index k are intentionally ignored, so don't waste effort clearing them. */
