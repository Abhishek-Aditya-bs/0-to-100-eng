/*
Problem 39: Number of Sub-arrays With Odd Sum  [Arrays & Hashing | Medium]
LeetCode: 1524 - https://leetcode.com/problems/number-of-sub-arrays-with-odd-sum/

--- PROBLEM STATEMENT ---
Given an array of integers arr, return the number of subarrays with an ODD sum. Since the
answer can be very large, return it modulo 10^9 + 7. A subarray is a contiguous non-empty
sequence of elements.

Constraints:
- 1 <= arr.length <= 10^5
- 1 <= arr[i] <= 100

Example:
Input:  arr = [1,3,5]
Output: 4
(Subarrays and sums: [1]=1, [1,3]=4, [1,3,5]=9, [3]=3, [3,5]=8, [5]=5. Odd sums: 1,9,3,5
 -> 4 subarrays.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach iterates over all start indices, extends an end index while keeping a
running sum, and increments a counter whenever that sum is odd. This examines every one of
the O(n^2) subarrays. For n up to 10^5 that's ~10^10 operations, far too slow. It's a correct
and intuitive baseline but ignores the parity structure that lets us solve it in linear time.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a subarray (i, j] has an odd sum iff prefixSum[j] and prefixSum[i] have DIFFERENT
parities. So I only need to track how many prefix sums so far are even versus odd. Walking the
array with a running parity: if the current prefix is odd, every earlier EVEN prefix yields an
odd subarray (add evenCount); if it's even, add oddCount. I seed evenCount = 1 for the empty
prefix and update counts as I go, taking everything mod 10^9+7. One O(n) pass, O(1) space.
*/

class NumberOfSubarraysWithOddSum {
    public int numOfSubarrays(int[] arr) {
        final int MOD = 1_000_000_007;
        int even = 1; // empty prefix sum is even (count = 1)
        int odd = 0;  // no odd prefix seen yet
        int result = 0;
        int parity = 0; // running prefix-sum parity (0 = even, 1 = odd)

        for (int x : arr) {
            parity ^= (x & 1);          // toggle parity if x is odd
            if (parity == 1) {
                // current prefix odd -> pair with each earlier EVEN prefix to get odd subarrays
                result = (result + even) % MOD;
                odd++;                  // record this odd prefix
            } else {
                // current prefix even -> pair with each earlier ODD prefix
                result = (result + odd) % MOD;
                even++;                 // record this even prefix
            }
        }
        return result;
    }

    public static void main(String[] args) {
        NumberOfSubarraysWithOddSum sol = new NumberOfSubarraysWithOddSum();
        System.out.println(sol.numOfSubarrays(new int[]{1, 3, 5}));       // expected 4
        System.out.println(sol.numOfSubarrays(new int[]{2, 4, 6}));       // expected 0
        System.out.println(sol.numOfSubarrays(new int[]{1, 2, 3, 4, 5, 6, 7})); // expected 16
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Only parities matter, not actual sums. Seed even = 1 for the empty prefix.
   Take mod at every addition; the running result fits in int after each % MOD. */
