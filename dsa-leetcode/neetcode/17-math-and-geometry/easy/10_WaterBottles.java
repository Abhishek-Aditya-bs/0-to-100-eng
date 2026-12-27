/*
Problem 10: Water Bottles  [Math & Geometry | Easy]
LeetCode: 1518 - https://leetcode.com/problems/water-bottles/

--- PROBLEM STATEMENT ---
There are numBottles full water bottles. You can exchange numExchange EMPTY bottles for one
full bottle. Drinking a full bottle turns it into an empty bottle. Return the maximum number
of water bottles you can drink.
Constraints: 1 <= numBottles <= 100; 2 <= numExchange <= 100.

Example:
  Input:  numBottles = 9, numExchange = 3
  Output: 13
  (drink 9 -> 9 empties; exchange 9/3 = 3 full, drink them -> total 12, 3 empties; exchange
   3/3 = 1 full, drink -> total 13, 1 empty left, can't exchange)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate the obvious way: drink all full bottles (add to total, they become empties), then
while empties >= numExchange, exchange floor(empties / numExchange) for that many new full
bottles, drink them, and update empties = (empties % numExchange) + newFull. Loop until you
cannot exchange. This is correct and runs in O(log) rounds, which is plenty fast for the
constraints, so it is the natural interview answer.

--- OPTIMAL (how I'd explain it in an interview) ---
There is a closed form: each exchange of numExchange empties yields 1 new bottle while
consuming (numExchange - 1) bottles net from the empty pool. So beyond the initial numBottles
drinks, the number of extra bottles obtained is (numBottles - 1) / (numExchange - 1), giving a
total of numBottles + (numBottles - 1) / (numExchange - 1). I'll present the clear simulation
since it is easy to reason about and verify, and note the O(1) formula as a bonus.
*/

class WaterBottles {

    static int numWaterBottles(int numBottles, int numExchange) {
        int total = numBottles;        // we drink all initial full bottles
        int empty = numBottles;        // each drunk bottle becomes an empty
        while (empty >= numExchange) {
            int newFull = empty / numExchange;       // bottles obtained by exchanging
            total += newFull;                        // drink the new bottles
            empty = empty % numExchange + newFull;   // leftover empties + newly emptied
        }
        return total;
    }

    public static void main(String[] args) {
        System.out.println(numWaterBottles(9, 3));    // 13
        System.out.println(numWaterBottles(15, 4));   // 19
        System.out.println(numWaterBottles(5, 5));    // 6
    }
}

/* COMPLEXITY: Time O(log_numExchange numBottles), Space O(1). (Closed form: numBottles +
   (numBottles-1)/(numExchange-1), O(1).)
   TIPS/GOTCHAS: Carry over leftover empties (empty % numExchange) into the next round - a
   common bug is dropping them. Newly drunk bottles also become empties. */
