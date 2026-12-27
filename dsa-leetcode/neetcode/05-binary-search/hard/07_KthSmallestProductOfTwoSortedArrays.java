/*
Problem 07: Kth Smallest Product of Two Sorted Arrays  [Binary Search | Hard]
LeetCode: 2040 - https://leetcode.com/problems/kth-smallest-product-of-two-sorted-arrays/

--- PROBLEM STATEMENT ---
Given two sorted 0-indexed integer arrays nums1 and nums2 and an integer k, return the
k-th (1-based) smallest product nums1[i] * nums2[j] over all 0 <= i < nums1.length and
0 <= j < nums2.length.
Constraints:
  1 <= nums1.length, nums2.length <= 5*10^4
  -10^5 <= nums1[i], nums2[j] <= 10^5  (arrays sorted ascending)
  1 <= k <= nums1.length * nums2.length
Example:
  Input: nums1 = [-2,-1,0,1,2], nums2 = [-3,-1,2,4,5], k = 3
  Output: -6
  Explanation: the 3 smallest products are (-2)*5=-10, (-2)*4=-8, 2*(-3)=-6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach forms all len1*len2 products, sorts them, and returns index k-1. With
both arrays up to 5*10^4, that is up to 2.5*10^9 products: impossible to store or sort in
time or memory. So enumeration is purely conceptual and cannot run at scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on the answer product value x over the range [-1e10, 1e10] (since products
fit in long). The feasibility check counts how many products are <= x; I want the smallest
x for which that count is >= k. For each nums1[i] I count matching nums2[j] in O(log n)
using the sign of nums1[i]: if positive, products increase with nums2 so I count nums2[j]
<= x/nums1[i] (use floor division); if negative, products decrease so I count nums2[j] >=
ceil(x/nums1[i]); if zero, all products are 0 and contribute the full length when x >= 0.
Each count is O(len1 * log(len2)); total O(len1 * log(len2) * log(range)).
*/

class KthSmallestProductOfTwoSortedArrays {

    // Count of pairs whose product is <= x.
    private static long countLE(int[] nums1, int[] nums2, long x) {
        long count = 0;
        int n = nums2.length;
        for (int a : nums1) {
            if (a > 0) {
                // product a*nums2[j] <= x  <=>  nums2[j] <= x/a  (floor division for the bound)
                long bound = floorDiv(x, a);
                count += upperCount(nums2, bound); // # of nums2[j] <= bound
            } else if (a < 0) {
                // dividing by negative flips inequality: nums2[j] >= ceil(x/a)
                long bound = ceilDiv(x, a);
                count += n - lowerCount(nums2, bound); // # of nums2[j] >= bound
            } else { // a == 0 -> every product is 0
                if (x >= 0) count += n;             // all 0 products are <= x
            }
        }
        return count;
    }

    // # of elements <= target (upper bound index).
    private static int upperCount(int[] arr, long target) {
        int lo = 0, hi = arr.length;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (arr[mid] <= target) lo = mid + 1;
            else hi = mid;
        }
        return lo; // count of elements <= target
    }

    // index of first element >= target (lower bound) == count of elements < target.
    private static int lowerCount(int[] arr, long target) {
        int lo = 0, hi = arr.length;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (arr[mid] < target) lo = mid + 1;
            else hi = mid;
        }
        return lo; // count of elements < target
    }

    private static long floorDiv(long x, long d) { return Math.floorDiv(x, d); }
    private static long ceilDiv(long x, long d) {
        // ceil(x/d) = floor((x + sign-adjust)/d); use -floorDiv(-x,d) which equals ceil.
        return -Math.floorDiv(-x, d);
    }

    public static long kthSmallestProduct(int[] nums1, int[] nums2, long k) {
        long lo = -10_000_000_000L; // -1e5 * 1e5 = -1e10 lower bound
        long hi =  10_000_000_000L; //  1e10 upper bound
        // Find smallest product value x with at least k products <= x.
        while (lo < hi) {
            long mid = Math.floorDiv(lo + hi, 2); // floor toward -inf for negatives
            if (countLE(nums1, nums2, mid) >= k) {
                hi = mid;       // enough products <= mid; answer is <= mid
            } else {
                lo = mid + 1;   // too few; need larger value
            }
        }
        return lo;
    }

    public static void main(String[] args) {
        System.out.println(kthSmallestProduct(new int[]{2,5}, new int[]{3,4}, 2));                 // 8
        System.out.println(kthSmallestProduct(new int[]{-4,-2,0,3}, new int[]{2,4}, 6));           // 0
        System.out.println(kthSmallestProduct(new int[]{-2,-1,0,1,2}, new int[]{-3,-1,2,4,5}, 3)); // -6
    }
}

/* COMPLEXITY: Time O(len1 * log(len2) * log(range)), Space O(1).
TIPS/GOTCHAS: Use long everywhere (products reach 1e10). Sign of nums1[i] decides the
inequality direction; use floorDiv/ceilDiv carefully so negative divisions round correctly. */
