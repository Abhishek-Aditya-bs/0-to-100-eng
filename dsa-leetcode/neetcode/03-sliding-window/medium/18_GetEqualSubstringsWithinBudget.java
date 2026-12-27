/*
Problem 18: Get Equal Substrings Within Budget  [Sliding Window | Medium]
LeetCode: 1208 - https://leetcode.com/problems/get-equal-substrings-within-budget/

--- PROBLEM STATEMENT ---
You are given two strings s and t of the same length and an integer maxCost. Changing the
i-th character of s to the i-th character of t costs |s[i] - t[i]| (absolute difference of
ASCII values). Return the maximum length of a substring of s that can be changed to be the
same as the corresponding substring of t, such that the total cost is <= maxCost. If there
is no such substring, return 0.

Constraints: 1 <= s.length == t.length <= 1e5; 0 <= maxCost <= 1e6; s, t are lowercase English.

Example:
  Input:  s = "abcd", t = "bcdf", maxCost = 3
  Output: 3
  Explanation: "abc" -> "bcd" costs 1+1+1 = 3 <= 3, length 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build a cost array where cost[i] = |s[i]-t[i]|. Then for every starting index, extend
rightward summing costs until the budget is exceeded, recording the longest valid length.
That double loop is O(n^2) time, O(n) space — too slow for n = 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute cost[i] = |s[i]-t[i]|; now we need the longest subarray of cost with sum <=
maxCost. Since all costs are non-negative, use a variable-size sliding window: add cost[right]
to a running window sum; whenever the sum exceeds maxCost, shrink from the left until it is
within budget again. The maximum window length seen is the answer. O(n) time, O(1) space.
*/

class GetEqualSubstringsWithinBudget {

    public int equalSubstring(String s, String t, int maxCost) {
        int left = 0, windowCost = 0, best = 0;
        for (int right = 0; right < s.length(); right++) {
            // cost to convert this position
            windowCost += Math.abs(s.charAt(right) - t.charAt(right));
            while (windowCost > maxCost) {     // over budget -> shrink from the left
                windowCost -= Math.abs(s.charAt(left) - t.charAt(left));
                left++;
            }
            best = Math.max(best, right - left + 1); // valid window length
        }
        return best;
    }

    public static void main(String[] args) {
        GetEqualSubstringsWithinBudget s = new GetEqualSubstringsWithinBudget();
        System.out.println(s.equalSubstring("abcd", "bcdf", 3)); // 3
        System.out.println(s.equalSubstring("abcd", "cdef", 3)); // 1
        System.out.println(s.equalSubstring("krrgw", "zjxss", 19)); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Reduces to "longest subarray with sum <= maxCost"; non-negative costs make the window monotonic. maxCost can be 0, which is fine — only zero-cost (already-equal) runs qualify. */
