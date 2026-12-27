/*
Problem 13: Find The Kth Largest Integer In The Array  [Heap / Priority Queue | Medium]
LeetCode: 1985 - https://leetcode.com/problems/find-the-kth-largest-integer-in-the-array/

--- PROBLEM STATEMENT ---
You are given an array of strings nums and an integer k. Each string in nums represents an integer
without leading zeros. Return the string that represents the k-th largest integer in nums.
Duplicate numbers are counted as distinct elements (e.g. "1","2","2" -> 2nd largest is "2").
Constraints: 1 <= k <= nums.length <= 1e4; 1 <= nums[i].length <= 100; nums[i] has no leading zeros.
Because values can be up to 100 digits, you cannot parse them into int/long.

Example:
  Input:  nums = ["3","6","7","10"], k = 4
  Output: "3"
  Explanation: sorted ascending by value -> ["3","6","7","10"]; the 4th largest is "3".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort the whole array with a comparator that compares numbers correctly (by length first, then
lexicographically when lengths are equal, since no leading zeros). Then index into the sorted array
to pick the k-th largest. Sorting costs O(n log n) comparisons where each comparison is O(L) for
string length L, and we only actually need one element, so we do more work than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
We only need the k-th largest, so maintain a min-heap of size k using a numeric string comparator
(longer string is the larger number; equal length compares lexicographically). Push each string;
whenever the heap exceeds size k, pop the smallest. After processing all elements the heap holds the
k largest values and its root (the minimum of those) is exactly the k-th largest. This is
O(n log k) time and O(k) space. (Quickselect with the same comparator gives O(n) average as an alt.)
*/

import java.util.PriorityQueue;

class FindTheKthLargestIntegerInTheArray {

    public String kthLargestNumber(String[] nums, int k) {
        // Min-heap ordered by numeric value of the strings.
        PriorityQueue<String> heap = new PriorityQueue<>(
                FindTheKthLargestIntegerInTheArray::compareNumStrings);

        for (String num : nums) {
            heap.offer(num);
            // Keep only the k largest seen so far.
            if (heap.size() > k) heap.poll();
        }
        // The smallest of the k largest is the k-th largest overall.
        return heap.peek();
    }

    // Returns negative if a < b numerically, positive if a > b, 0 if equal.
    private static int compareNumStrings(String a, String b) {
        // No leading zeros => more digits means a strictly larger number.
        if (a.length() != b.length()) return a.length() - b.length();
        // Same length => lexicographic order matches numeric order.
        return a.compareTo(b);
    }

    public static void main(String[] args) {
        FindTheKthLargestIntegerInTheArray s = new FindTheKthLargestIntegerInTheArray();
        System.out.println(s.kthLargestNumber(new String[]{"3", "6", "7", "10"}, 4)); // "3"
        System.out.println(s.kthLargestNumber(new String[]{"2", "21", "12", "1"}, 3)); // "2"
        System.out.println(s.kthLargestNumber(new String[]{"0", "0"}, 2));            // "0"
    }
}

/* COMPLEXITY: Time O(n log k), Space O(k).
   TIPS/GOTCHAS: Values can be up to 100 digits, so NEVER parse to int/long; compare strings by
   length then lexicographically (valid because there are no leading zeros). */
