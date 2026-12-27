/*
Problem 05: Number of Visible People in a Queue  [Stack | Hard]
LeetCode: 1944 - https://leetcode.com/problems/number-of-visible-people-in-a-queue/

--- PROBLEM STATEMENT ---
n people stand in a queue numbered 0..n-1 left to right. Array heights gives distinct heights.
Person i can SEE person j (to their right, i < j) if everyone between them is strictly shorter
than BOTH person i and person j, i.e. min(heights[i],heights[j]) > heights[k] for all i<k<j.
Return an array answer where answer[i] = number of people person i can see to their right.
Constraints: 1 <= n <= 10^5, 1 <= heights[i] <= 10^5, all heights distinct.

Example:
  Input:  heights = [10,6,8,5,11,9]
  Output: [3,1,2,1,1,0]
  Person 0 (h=10) sees persons 1(6), 2(8), 4(11): the first two shorter, then 11 blocks; count 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each person i, walk rightward keeping track of the tallest person seen so far. Count person
j if heights[j] is greater than every person strictly between i and j (track a running max of
the in-between heights). Stop counting further once you pass someone taller than person i, since
they block all later views. This is O(n^2) time in the worst case (e.g. increasing heights) and
O(1) extra space.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a monotonic decreasing stack scanned from right to left. For each person i, pop everyone on
the stack shorter than person i: each pop is someone person i can see (they were the next visible
to their right before being blocked). Every pop increments answer[i]. If after popping the stack
is still non-empty, person i can also see that taller person (one more), then stop. Push person i.
The stack stays decreasing in height. Each person is pushed and popped once, so O(n) total.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class NumberOfVisiblePeopleInAQueue {

    public int[] canSeePersonsCount(int[] heights) {
        int n = heights.length;
        int[] answer = new int[n];
        Deque<Integer> stack = new ArrayDeque<>(); // heights, monotonically decreasing top->bottom

        // Scan right to left so the stack holds candidates person i might see.
        for (int i = n - 1; i >= 0; i--) {
            int count = 0;
            // Pop everyone shorter than person i; person i can see each of them.
            while (!stack.isEmpty() && stack.peek() < heights[i]) {
                stack.pop();
                count++;
            }
            // If a taller person remains, person i can also see that one (the blocker).
            if (!stack.isEmpty()) count++;
            answer[i] = count;
            stack.push(heights[i]); // person i becomes a candidate for those to the left
        }
        return answer;
    }

    public static void main(String[] args) {
        NumberOfVisiblePeopleInAQueue s = new NumberOfVisiblePeopleInAQueue();
        int[] r1 = s.canSeePersonsCount(new int[]{10, 6, 8, 5, 11, 9});
        System.out.print("[");
        for (int i = 0; i < r1.length; i++) System.out.print(r1[i] + (i + 1 < r1.length ? "," : ""));
        System.out.println("]"); // [3,1,2,1,1,0]

        int[] r2 = s.canSeePersonsCount(new int[]{5, 1, 2, 3, 10});
        System.out.print("[");
        for (int i = 0; i < r2.length; i++) System.out.print(r2[i] + (i + 1 < r2.length ? "," : ""));
        System.out.println("]"); // [4,1,1,1,0]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: The "+1 for the remaining taller person" is the easy thing to forget - person i
   can see the first person taller than themselves, but no one beyond. Scanning right-to-left with
   a decreasing stack is the clean direction. */
