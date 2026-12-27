/*
Problem 12: Find the Punishment Number of an Integer  [Math & Geometry | Medium]
LeetCode: 2698 - https://leetcode.com/problems/find-the-punishment-number-of-an-integer/

--- PROBLEM STATEMENT ---
Given a positive integer n, return the punishment number of n.
The punishment number is the sum of i*i for every integer i in [1, n] such that
the decimal string of i*i can be partitioned into contiguous substrings whose
integer values sum to i.
Constraints: 1 <= n <= 1000.
Example: Input n = 10  ->  Output 182
  Valid i: 1 (1=1), 9 (81 -> 8+1=9), 10 (100 -> 10+0=10).
  Sum of squares = 1 + 81 + 100 = 182.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each i from 1 to n, compute square = i*i, turn it into a string, and try every
possible way to split that string into contiguous pieces; for each split, sum the
piece values and check if it equals i. Generating all splits of a string of length
L costs 2^(L-1) combinations, and we do this for n numbers, so roughly O(n * 2^L).
For n up to 1000, squares have at most 7 digits, so this is actually feasible but
wasteful because it explores splits that can never reach the target.

--- OPTIMAL (how I'd explain it in an interview) ---
Use backtracking with pruning on the digit string of i*i. Walk a position index and
try taking the next 1..k digits as one chunk, adding it to a running sum, and recurse
on the remainder; succeed when we consume the whole string AND the running sum equals
i. Prune as soon as the running sum exceeds i. This early cutoff makes each check very
fast. Sum i*i for every i that passes. Total work is bounded by n times the (small)
partition search of a <=7-digit string.
*/

class FindThePunishmentNumberOfAnInteger {
    public int punishmentNumber(int n) {
        int total = 0;
        for (int i = 1; i <= n; i++) {
            String sq = Integer.toString(i * i);
            if (canPartition(sq, 0, i, 0)) {  // does sq split into parts summing to i?
                total += i * i;
            }
        }
        return total;
    }

    // pos = index in s; target = i; sum = accumulated value of chosen chunks so far.
    private boolean canPartition(String s, int pos, int target, int sum) {
        if (pos == s.length()) {
            return sum == target;     // consumed all digits; valid only if sum hit target
        }
        if (sum > target) {
            return false;             // prune: cannot decrease sum, already overshot
        }
        int val = 0;
        // Try every prefix starting at pos as the next chunk.
        for (int end = pos; end < s.length(); end++) {
            val = val * 10 + (s.charAt(end) - '0');   // extend current chunk
            if (canPartition(s, end + 1, target, sum + val)) {
                return true;
            }
        }
        return false;
    }

    public static void main(String[] args) {
        FindThePunishmentNumberOfAnInteger s = new FindThePunishmentNumberOfAnInteger();
        System.out.println(s.punishmentNumber(10));  // expect 182
        System.out.println(s.punishmentNumber(37));  // expect 1478
    }
}

/* COMPLEXITY: Time O(n * 2^d) worst case where d = digits in i*i (<=7), heavily pruned;
   Space O(d) recursion depth.
   TIPS/GOTCHAS: Prune when running sum > target; remember to require pos==len AND sum==target. */
