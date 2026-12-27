/*
Problem 05: Calculate Money in Leetcode Bank  [Math & Geometry | Easy]
LeetCode: 1716 - https://leetcode.com/problems/calculate-money-in-leetcode-bank/

--- PROBLEM STATEMENT ---
Hercy saves money. On Monday he puts in 1 dollar. Each following day of the same week he
puts in 1 more than the previous day. Every Monday he puts in 1 more than the previous
Monday. Given n days, return the total amount in the bank after exactly n days.
Constraints: 1 <= n <= 1000.

Example:
  Input:  n = 4
  Output: 10   (1 + 2 + 3 + 4)
  (n = 10 -> 37: week1 = 1..7 = 28, then Mon=2, Tue=3, Wed=4 = 9, total 37)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate day by day: keep the current Monday's base amount and a per-day deposit. Each day
add the deposit to a running total, increment the deposit; when a week boundary is hit, bump
the Monday base by 1 and reset the daily deposit to that base. This is straightforward O(n)
time and O(1) space and is perfectly acceptable here, but we can also derive a closed form.

--- OPTIMAL (how I'd explain it in an interview) ---
Note that a full week starting at base b deposits b + (b+1) + ... + (b+6) = 7b + 21. The
first week has base 1, the next base 2, and so on, so full weeks form an arithmetic series.
Let w = n / 7 complete weeks: their total is 28*w + 21*(0+1+...+(w-1)) = 28w + 21*w*(w-1)/2.
The leftover r = n % 7 days start at base (w + 1) and deposit (w+1) + (w+2) + ... for r days.
Summing both pieces gives O(1). The simulation is clearer though, so I'll show that.
*/

class CalculateMoneyInLeetcodeBank {

    static int totalMoney(int n) {
        int total = 0;
        int monday = 1;     // amount deposited on the current week's Monday
        int day = 0;        // 0..6 within the week
        int deposit = monday;
        for (int i = 0; i < n; i++) {
            total += deposit;   // deposit today
            day++;
            if (day == 7) {     // week finished -> next Monday is +1, reset cycle
                day = 0;
                monday++;
                deposit = monday;
            } else {
                deposit++;      // each weekday is +1 over the previous day
            }
        }
        return total;
    }

    public static void main(String[] args) {
        System.out.println(totalMoney(4));   // 10
        System.out.println(totalMoney(10));  // 37
        System.out.println(totalMoney(20));  // 96
    }
}

/* COMPLEXITY: Time O(n), Space O(1). (Closed form is O(1) but the simulation is clearer.)
   TIPS/GOTCHAS: The +1 reset happens on the Monday (week boundary), not every day.
   Easy to mishandle the day == 7 transition. */
