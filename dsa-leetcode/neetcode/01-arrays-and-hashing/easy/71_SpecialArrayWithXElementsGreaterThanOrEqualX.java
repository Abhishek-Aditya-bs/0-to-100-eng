/*
Problem 71: Special Array with X Elements Greater than or Equal X  [Arrays & Hashing | Easy]
LeetCode: 1608 - https://leetcode.com/problems/special-array-with-x-elements-greater-than-or-equal-x/

--- PROBLEM STATEMENT ---
An array nums of non-negative integers is "special" if there exists a number x such that
EXACTLY x numbers in nums are GREATER THAN OR EQUAL TO x. x does not have to be an element
of nums. If nums is special, return that unique x; otherwise return -1. It can be proven
that if such x exists it is unique.

Constraints:
  - 1 <= nums.length <= 100
  - 0 <= nums[i] <= 1000

Example:
  Input:  nums = [0,4,3,0,4]
  Output: 3
  Explanation: There are exactly 3 values (4, 3, 4) that are >= 3, so x = 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Candidate values of x range from 0 to n (the array length), since at most n elements can
be >= x. For each candidate x in that range, scan nums and count how many elements are
>= x; if that count equals x, return x. If no candidate works, return -1. This double
loop is O(n^2) time and O(1) space - perfectly fine for n=100 but recountable per x.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort nums ascending. For each candidate x from 1 to n, the number of elements >= x equals
n minus the count of elements strictly less than x; using binary search (or the sorted
order) we can find the first index whose value is >= x, giving "count >= x" in O(log n).
When that count equals x we've found the answer. Alternatively, a bucket/counting array of
sizes 0..n with a suffix sum answers each x in O(1). Sorting is O(n log n) time, O(1)
extra; counting-sort style is O(n + maxVal). Both beat the naive recount.
*/

import java.util.Arrays;

class SpecialArrayWithXElementsGreaterThanOrEqualX {

    public int specialArray(int[] nums) {
        Arrays.sort(nums); // Ascending order lets us count ">= x" via a binary search.
        int n = nums.length;

        // x can be 0..n. We test each candidate x.
        for (int x = 1; x <= n; x++) {
            // Find the count of elements >= x using the first index where nums[idx] >= x.
            int idx = lowerBound(nums, x); // first position with value >= x.
            int countGE = n - idx;         // everything from idx onward is >= x.
            if (countGE == x) {
                return x; // Exactly x elements are >= x -> special.
            }
        }
        return -1; // No valid x.
    }

    // Returns the first index i where arr[i] >= key (standard lower_bound).
    private int lowerBound(int[] arr, int key) {
        int lo = 0, hi = arr.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1; // Unsigned shift avoids overflow.
            if (arr[mid] >= key) hi = mid;   // mid qualifies; search left half too.
            else lo = mid + 1;               // mid too small; go right.
        }
        return lo;
    }

    public static void main(String[] args) {
        SpecialArrayWithXElementsGreaterThanOrEqualX sol = new SpecialArrayWithXElementsGreaterThanOrEqualX();
        System.out.println(sol.specialArray(new int[]{0, 4, 3, 0, 4})); // 3
        System.out.println(sol.specialArray(new int[]{3, 5}));          // 2
        System.out.println(sol.specialArray(new int[]{0, 0}));          // -1
    }
}

/* COMPLEXITY: Time O(n log n) (sort + n binary searches), Space O(1).  TIPS/GOTCHAS: x ranges only 0..n;
   x need NOT be in nums. Counting-sort with a suffix-count array gives an O(n + maxVal) alternative. */
