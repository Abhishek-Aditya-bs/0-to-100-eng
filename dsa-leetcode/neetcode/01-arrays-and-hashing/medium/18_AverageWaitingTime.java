/*
Problem 18: Average Waiting Time  [Arrays & Hashing | Medium]
LeetCode: 1701 - https://leetcode.com/problems/average-waiting-time/

--- PROBLEM STATEMENT ---
There is a restaurant with a single chef. You are given an array customers where
customers[i] = [arrival_i, time_i]:
  - arrival_i is the arrival time of the i-th customer (arrivals are non-decreasing).
  - time_i is the time needed to prepare that customer's order.
The chef serves customers in input order, one at a time, starting each order as soon as he is idle.
A customer's waiting time is (finish time - arrival time).
Return the average waiting time over all customers. Answers within 1e-5 are accepted.

Constraints:
  1 <= customers.length <= 10^5
  1 <= arrival_i, time_i <= 10^4
  arrival_i is non-decreasing.

Example:
  Input:  customers = [[1,2],[2,5],[4,3]]
  Output: 5.00000
  Cust1: starts 1, finishes 3, wait 2. Cust2: starts 3, finishes 8, wait 6.
  Cust3: starts 8, finishes 11, wait 7.  Average = (2+6+7)/3 = 5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't really a meaningfully different "brute force" here since service is strictly sequential.
A naive framing would simulate a clock tick by tick, advancing time unit by unit and assigning the chef
to the next order whenever idle, accumulating waits. That tick-level simulation is unnecessary work
proportional to the total time span rather than the number of customers.

--- OPTIMAL (how I'd explain it in an interview) ---
Track a single variable curTime = when the chef becomes free. For each customer in order, the chef can
only start at max(curTime, arrival): if he is idle he begins at arrival, otherwise he begins when the
previous order finishes. Set curTime = startTime + prepTime; the customer's wait is curTime - arrival.
Sum all waits and divide by n. One linear pass, O(1) extra space. Use a long accumulator for the total
to avoid overflow before the final division.
*/

class AverageWaitingTime {

    double averageWaitingTime(int[][] customers) {
        long totalWait = 0;     // sum of all waiting times (long to avoid overflow)
        long curTime = 0;       // moment the chef becomes free
        for (int[] c : customers) {
            int arrival = c[0], prep = c[1];
            // Chef starts at the later of "now free" and "customer arrived".
            long start = Math.max(curTime, arrival);
            curTime = start + prep;             // chef busy until this finishes
            totalWait += curTime - arrival;     // this customer's waiting time
        }
        return (double) totalWait / customers.length;
    }

    public static void main(String[] args) {
        AverageWaitingTime s = new AverageWaitingTime();
        System.out.println(s.averageWaitingTime(new int[][]{{1, 2}, {2, 5}, {4, 3}}));        // 5.0
        System.out.println(s.averageWaitingTime(new int[][]{{5, 2}, {5, 4}, {10, 3}, {20, 1}})); // 3.25
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: the chef starts at max(curTime, arrival) not just
   curTime (he may be idle waiting for the next arrival); accumulate the total in a long, divide once. */
