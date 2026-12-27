/*
Problem 27: Find the Winner of the Circular Game  [Math & Geometry | Medium]
LeetCode: 1823 - https://leetcode.com/problems/find-the-winner-of-the-circular-game/

--- PROBLEM STATEMENT ---
There are n friends numbered 1..n sitting in a circle. Starting from friend 1,
count k friends clockwise (the starting friend is the 1st counted); the k-th
friend leaves the circle. Continue counting the next k starting from the friend
right after the one who left. The last remaining friend wins. Return the winner's
number. (This is the Josephus problem.)

Constraints: 1 <= k <= n <= 500.

Example:
  Input: n = 5, k = 2
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate directly with a list (or queue) of n friends: repeatedly advance k-1
positions and remove the k-th, until one remains. Using an ArrayList, each removal
is O(n) due to shifting, giving O(n^2) overall. A queue/rotation simulation is also
O(n*k). Space is O(n). Works fine for n<=500 but doesn't scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the Josephus recurrence. Define winner(n) as the 0-indexed position of the
survivor among n people. Base case winner(1) = 0. The recurrence is
winner(i) = (winner(i-1) + k) % i, because after the first elimination the problem
reduces to i-1 people but with the indices shifted by k. Build it bottom-up from 1
to n, then convert the 0-indexed result to 1-indexed by adding 1. O(n) time, O(1).
*/

class FindTheWinnerOfTheCircularGame {

    public int findTheWinner(int n, int k) {
        // winner = 0-indexed survivor; base case: with 1 person the survivor is index 0.
        int winner = 0;
        // Build up the answer for circles of size 2..n using the Josephus recurrence.
        for (int size = 2; size <= n; size++) {
            winner = (winner + k) % size;
        }
        // Convert 0-indexed result to the 1-indexed friend number.
        return winner + 1;
    }

    public static void main(String[] args) {
        FindTheWinnerOfTheCircularGame sol = new FindTheWinnerOfTheCircularGame();
        System.out.println(sol.findTheWinner(5, 2)); // 3
        System.out.println(sol.findTheWinner(6, 5)); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The recurrence is 0-indexed; add 1 at the end. Don't forget % size uses the growing size, not n. */
