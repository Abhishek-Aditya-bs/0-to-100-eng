/*
Problem 03: Minimum Number of Moves to Seat Everyone  [Greedy | Easy]
LeetCode: 2037 - https://leetcode.com/problems/minimum-number-of-moves-to-seat-everyone/

--- PROBLEM STATEMENT ---
There are n seats and n students. `seats[i]` is the position of the i-th seat and
`students[j]` is the position of the j-th student. In one move you may shift any single
student's position by +1 or -1. Multiple students may not share a seat; each seat gets
exactly one student. Return the minimum total number of moves to seat all students.
Constraints: 1 <= n <= 100, 1 <= seats[i], students[i] <= 100.
Example: Input seats = [3,1,5], students = [2,7,4] -> Output 4
(sort -> seats [1,3,5], students [2,4,7]; moves |1-2|+|3-4|+|5-7| = 1+1+2 = 4).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat it as an assignment problem: try every permutation matching students to seats and sum
the absolute distances for each matching, keeping the minimum. With n up to 100 this is
O(n! * n), astronomically infeasible. Even a Hungarian-algorithm assignment at O(n^3) is
overkill here because the cost is one-dimensional absolute distance, which has special
structure we can exploit.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a 1-D matching with |position difference| cost, so the optimal assignment is the
sorted-to-sorted pairing: sort both arrays and pair the i-th smallest seat with the i-th
smallest student. By an exchange argument, if two pairs ever crossed (a smaller seat matched
to a larger student than a bigger seat), swapping them never increases total distance. Sum
|seats[i] - students[i]| over the sorted arrays. This is O(n log n) time, O(1) extra space.
*/

import java.util.Arrays;

class MinimumNumberOfMovesToSeatEveryone {
    static int minMovesToSeat(int[] seats, int[] students) {
        Arrays.sort(seats);    // sort both so i-th seat pairs with i-th student
        Arrays.sort(students);
        int moves = 0;
        for (int i = 0; i < seats.length; i++) {
            moves += Math.abs(seats[i] - students[i]); // cost = absolute distance
        }
        return moves;
    }

    public static void main(String[] args) {
        System.out.println(minMovesToSeat(new int[]{3, 1, 5}, new int[]{2, 7, 4})); // 4
        System.out.println(minMovesToSeat(new int[]{4, 1, 5, 9}, new int[]{1, 3, 2, 6})); // 7
    }
}

/* COMPLEXITY: Time O(n log n), Space O(1) (in-place sort).
   TIPS/GOTCHAS: The greedy sorted-to-sorted pairing is optimal for 1-D L1 matching;
   prove it with an exchange argument if asked. Use Math.abs for the per-pair distance. */
