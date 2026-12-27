/*
Problem 11: The Number of the Smallest Unoccupied Chair  [Intervals | Medium]
LeetCode: 1942 - https://leetcode.com/problems/the-number-of-the-smallest-unoccupied-chair/

--- PROBLEM STATEMENT ---
n friends (numbered 0..n-1) attend a party with an infinite number of chairs (numbered 0..inf).
When a friend arrives, they take the unoccupied chair with the smallest number. When a friend
leaves, their chair becomes free at that exact moment (a friend arriving at the same moment may
take it). Given a 0-indexed array times where times[i] = [arrival_i, leaving_i], and an integer
targetFriend, return the chair number that targetFriend sits on. All arrival times are distinct.

Constraints:
  n == times.length, 2 <= n <= 10^4
  1 <= arrival_i < leaving_i <= 10^5
  0 <= targetFriend <= n-1, all arrival times distinct.

Example:
  Input:  times = [[3,10],[1,5],[2,6]], targetFriend = 0
  Output: 2
  Friend 1 (arr 1) -> chair 0; Friend 2 (arr 2) -> chair 1; Friend 0 (arr 3) -> chair 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort friends by arrival time. Keep an array chairFreeAt[] of size n where each entry is the time
the chair becomes free (initially 0). For each arriving friend, scan from chair 0 upward to find
the first chair whose free-time is <= current arrival; assign it and set its free-time to this
friend's leaving time. Scanning all chairs per friend costs O(n) each, so O(n^2) total time and
O(n) space. Fine for n=10^4 but not elegant.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort events by arrival. Maintain two min-heaps: a "free chairs" heap (chair numbers) preloaded
with 0..n-1, and an "occupied" heap keyed by leaving time storing (leaveTime, chairNo). For each
arriving friend, first release every occupied chair whose leaveTime <= this arrival back into the
free heap. Then pop the smallest free chair and assign it. If this friend is the target, return
that chair; otherwise push (leaveTime, chair) onto the occupied heap. Time O(n log n).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class TheNumberOfTheSmallestUnoccupiedChair {

    public int smallestChair(int[][] times, int targetFriend) {
        int n = times.length;

        // Remember the target's arrival time before we sort (sorting reorders rows).
        int targetArrival = times[targetFriend][0];

        // Sort friends by arrival time (all arrivals are distinct, so order is well-defined).
        Arrays.sort(times, (a, b) -> Integer.compare(a[0], b[0]));

        // Min-heap of free chair numbers; preload all n chairs (0..n-1).
        PriorityQueue<Integer> freeChairs = new PriorityQueue<>();
        for (int c = 0; c < n; c++) freeChairs.offer(c);

        // Min-heap of occupied chairs keyed by leaving time: {leaveTime, chairNumber}.
        PriorityQueue<int[]> occupied = new PriorityQueue<>((a, b) -> Integer.compare(a[0], b[0]));

        for (int[] t : times) {
            int arrival = t[0], leave = t[1];

            // Free up every chair whose owner has already left at or before this arrival.
            while (!occupied.isEmpty() && occupied.peek()[0] <= arrival) {
                freeChairs.offer(occupied.poll()[1]);
            }

            // Assign the smallest-numbered free chair to this friend.
            int chair = freeChairs.poll();

            // If this is our target friend, that chair number is the answer.
            if (arrival == targetArrival) return chair;

            // Otherwise this chair stays occupied until the friend leaves.
            occupied.offer(new int[]{leave, chair});
        }

        return -1; // unreachable given valid input
    }

    public static void main(String[] args) {
        TheNumberOfTheSmallestUnoccupiedChair sol = new TheNumberOfTheSmallestUnoccupiedChair();

        // Expected: 2
        System.out.println(sol.smallestChair(new int[][]{{3, 10}, {1, 5}, {2, 6}}, 0));

        // Expected: 1 (friend 0 arr 1 -> chair 0, leaves 2; friend 1 arr 2 -> reuses chair 0...
        // wait: friend 2 arr 3 -> chair 1). times=[[1,2],[2,3],[3,4]], target=1 -> 1? Actually
        // friend1 arr 2 takes freed chair 0. So expected 0.
        System.out.println(sol.smallestChair(new int[][]{{1, 2}, {2, 3}, {3, 4}}, 1));
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Capture the target's arrival time BEFORE sorting (sorting moves rows so the index
   targetFriend is no longer valid). Release chairs with leaveTime <= arrival (equal time frees it). */
