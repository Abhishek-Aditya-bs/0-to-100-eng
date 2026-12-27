/*
Problem 12: Count Triplets That Can Form Two Arrays of Equal XOR  [Bit Manipulation | Medium]
LeetCode: 1442 - https://leetcode.com/problems/count-triplets-that-can-form-two-arrays-of-equal-xor/

--- PROBLEM STATEMENT ---
Given an integer array arr, pick three indices i, j, k with 0 <= i < j <= k < arr.length.
Define a = arr[i] ^ ... ^ arr[j-1] and b = arr[j] ^ ... ^ arr[k].
Return the number of triplets (i, j, k) such that a == b.
Constraints: 1 <= arr.length <= 300, 1 <= arr[i] <= 10^8.
Example: arr = [2,3,1,6,7] -> Output 4  (triplets (0,1,2),(0,2,2),(2,3,4),(2,4,4)).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Iterate over all i < j <= k, computing a as the XOR over [i, j-1] and b as the XOR over
[j, k] for each triple by scanning the ranges. Compare and count. With three nested index
loops plus inner XOR computation this is roughly O(n^4) (O(n^3) if you keep running XORs).
Correct but slow; fine only for tiny inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a == b is equivalent to a ^ b == 0, i.e. arr[i] ^ ... ^ arr[k] == 0. For any
fixed (i, k) where the whole subarray XORs to 0, EVERY split point j in (i, k] works, giving
(k - i) valid triplets. So build a prefix-XOR array (prefix[t] = XOR of first t elements);
the subarray [i..k] XORs to 0 exactly when prefix[i] == prefix[k+1]. Loop all pairs (i, k):
if prefixes match, add (k - i). This is a clean O(n^2) time, O(n) space solution.
*/

class CountTripletsThatCanFormTwoArraysOfEqualXor {

    public int countTriplets(int[] arr) {
        int n = arr.length;

        // prefix[t] = arr[0] ^ arr[1] ^ ... ^ arr[t-1]; prefix[0] = 0.
        int[] prefix = new int[n + 1];
        for (int t = 0; t < n; t++) {
            prefix[t + 1] = prefix[t] ^ arr[t];
        }

        int count = 0;
        // Subarray [i..k] XORs to 0  <=>  prefix[i] == prefix[k+1].
        // Each such subarray contributes (k - i) valid triplets (one per split j).
        for (int i = 0; i < n; i++) {
            for (int k = i + 1; k < n; k++) {
                if (prefix[i] == prefix[k + 1]) {
                    count += (k - i);
                }
            }
        }
        return count;
    }

    public static void main(String[] args) {
        CountTripletsThatCanFormTwoArraysOfEqualXor s = new CountTripletsThatCanFormTwoArraysOfEqualXor();
        System.out.println(s.countTriplets(new int[]{2, 3, 1, 6, 7})); // expected 4
        System.out.println(s.countTriplets(new int[]{1, 1, 1, 1, 1})); // expected 10
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: a==b reduces to whole-range XOR==0; each zero subarray adds (k-i), not 1.
   An O(n) hashmap variant exists but O(n^2) is plenty for n<=300 and easier to explain. */
