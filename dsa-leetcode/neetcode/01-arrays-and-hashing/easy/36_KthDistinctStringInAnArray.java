/*
Problem 36: Kth Distinct String in an Array  [Arrays & Hashing | Easy]
LeetCode: 2053 - https://leetcode.com/problems/kth-distinct-string-in-an-array/

--- PROBLEM STATEMENT ---
A distinct string is a string that is present only once in an array. Given an array
of strings arr and an integer k, return the kth distinct string present in arr. If
there are fewer than k distinct strings, return an empty string "". Note that the
strings are considered in the ORDER in which they appear in the array.

Constraints:
- 1 <= k <= arr.length <= 1000
- 1 <= arr[i].length <= 5
- arr[i] consists of lowercase English letters.

Example:
  Input:  arr = ["d","b","c","b","c","a"], k = 2
  Output: "a"
  (distinct strings, in order, are "d" then "a"; the 2nd is "a")
  Input:  arr = ["aaa","aa","a"], k = 1
  Output: "aaa"   (all are distinct; 1st is "aaa")
  Input:  arr = ["a","b","a"], k = 3
  Output: ""      (only one distinct string "b"; fewer than 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each string I could count how many times it appears in the whole array using a
nested scan, collect those that appear exactly once preserving order, and pick the
kth. Counting each string against all others is O(n) per string, so O(n^2) overall
(times string length for comparisons). Correct but wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is to count frequencies in one pass with a hash map, then make a
second pass over the array (preserving original order) emitting strings whose count
is exactly 1, decrementing k each time until it reaches 0. Returning on the kth
distinct string gives the answer; if we finish the loop without exhausting k, fewer
than k distinct strings exist so we return "". Two O(n) passes, O(n) space.
*/

import java.util.HashMap;
import java.util.Map;

class KthDistinctStringInAnArray {
    public String kthDistinct(String[] arr, int k) {
        // Count occurrences of each string.
        Map<String, Integer> count = new HashMap<>();
        for (String s : arr) {
            count.merge(s, 1, Integer::sum);
        }

        // Walk in original order; strings with count == 1 are distinct.
        for (String s : arr) {
            if (count.get(s) == 1) {
                k--;                 // found one more distinct string
                if (k == 0) return s; // this is the kth distinct one
            }
        }
        // Fewer than k distinct strings exist.
        return "";
    }

    public static void main(String[] args) {
        KthDistinctStringInAnArray sol = new KthDistinctStringInAnArray();
        System.out.println(sol.kthDistinct(new String[]{"d","b","c","b","c","a"}, 2)); // "a"
        System.out.println(sol.kthDistinct(new String[]{"aaa","aa","a"}, 1));          // "aaa"
        System.out.println(sol.kthDistinct(new String[]{"a","b","a"}, 3));             // ""
    }
}

/* COMPLEXITY: Time O(n * L) where L is max string length (for hashing), Space O(n).
   TIPS/GOTCHAS: The second pass must preserve original array order; decrement k only on count==1
   strings and return "" if you exhaust the array before k hits 0. */
