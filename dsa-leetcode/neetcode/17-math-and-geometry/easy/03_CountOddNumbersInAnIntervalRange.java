/*
Problem 03: Count Odd Numbers in an Interval Range  [Math & Geometry | Easy]
LeetCode: 1523 - https://leetcode.com/problems/count-odd-numbers-in-an-interval-range/

--- PROBLEM STATEMENT ---
Given two non-negative integers low and high, return the count of odd numbers between
low and high (inclusive).
Constraints: 0 <= low <= high <= 10^9.

Example:
  Input:  low = 3, high = 7
  Output: 3    (the odd numbers are 3, 5, 7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The obvious approach is to loop from low to high, test each value with i % 2 == 1, and
increment a counter. That is correct and simple but runs in O(high - low), which for the
constraint range up to 10^9 is far too slow. We want a closed-form O(1) formula instead.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a prefix-count idea: the number of odd integers in [0, x] is (x + 1) / 2 using integer
division (e.g. x=7 -> 4 odds: 1,3,5,7; x=6 -> 3 odds). Then the count in [low, high] is
f(high) - f(low - 1). This is O(1) time and space. Carefully handling low - 1 keeps the
boundary correct even when low is odd or zero.
*/

class CountOddNumbersInAnIntervalRange {

    static int countOdds(int low, int high) {
        // odds in [0, x] is (x+1)/2 ; subtract the prefix count up to low-1.
        return countUpTo(high) - countUpTo(low - 1);
    }

    // Number of odd integers in [0, x]; for x = -1 (when low = 0) this returns 0.
    static int countUpTo(int x) {
        return (x + 1) / 2;
    }

    public static void main(String[] args) {
        System.out.println(countOdds(3, 7));   // 3
        System.out.println(countOdds(8, 10));  // 1 (only 9)
        System.out.println(countOdds(0, 0));   // 0
    }
}

/* COMPLEXITY: Time O(1), Space O(1).
   TIPS/GOTCHAS: f(x) = (x+1)/2 for odds in [0,x]; answer = f(high) - f(low-1).
   low-1 can be -1 when low=0, and (-1+1)/2 = 0 which is correct. */
