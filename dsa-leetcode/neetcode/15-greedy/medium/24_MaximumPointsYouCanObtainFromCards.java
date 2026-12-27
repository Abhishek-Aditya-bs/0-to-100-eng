/*
Problem 24: Maximum Points You Can Obtain From Cards  [Greedy | Medium]
LeetCode: 1423 - https://leetcode.com/problems/maximum-points-you-can-obtain-from-cards/

--- PROBLEM STATEMENT ---
There are cards arranged in a row, with each card having a point value given by cardPoints[i].
In one step you take exactly one card from either the beginning or the end of the row. You must
take exactly k cards. Your score is the sum of the points of the cards you have taken. Return the
maximum score obtainable.

Constraints: 1 <= cardPoints.length <= 10^5; 1 <= cardPoints[i] <= 10^4; 1 <= k <= cardPoints.length.

Example:
  Input:  cardPoints = [1,2,3,4,5,6,1], k = 3
  Output: 12   (take the last three: 6 + 1 ... actually take 5,6,1 -> 12)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to enumerate every way to split k picks into "i from the front and k-i from
the back" for i = 0..k, summing each combination directly by re-iterating the front and back
segments. Computing each sum from scratch makes this O(k^2). Alternatively a recursion exploring
take-front vs take-back is O(2^k). Both are wasteful given the structure.

--- OPTIMAL (how I'd explain it in an interview) ---
Since we take k cards from the ends, the n-k cards left untouched form a contiguous window in the
middle. Maximizing the score we take is equivalent to minimizing the sum of that untouched window
of fixed size (n - k). So slide a window of size n-k across the array, track the minimum window
sum, and answer = totalSum - minWindowSum. This is a single O(n) sliding-window pass. (Edge case:
if k == n, we take everything, answer = totalSum.)
*/

class MaximumPointsYouCanObtainFromCards {
    public int maxScore(int[] cardPoints, int k) {
        int n = cardPoints.length;
        int windowSize = n - k;                      // cards we leave behind (contiguous middle)
        int total = 0;
        for (int p : cardPoints) total += p;         // sum of all cards
        if (windowSize == 0) return total;           // take every card

        // Sum of the first window of size windowSize.
        int windowSum = 0;
        for (int i = 0; i < windowSize; i++) windowSum += cardPoints[i];

        int minWindow = windowSum;                   // smallest untouched-window sum so far
        // Slide the window one step at a time.
        for (int i = windowSize; i < n; i++) {
            windowSum += cardPoints[i] - cardPoints[i - windowSize]; // add new, drop old
            minWindow = Math.min(minWindow, windowSum);
        }
        return total - minWindow;                    // taken = everything minus the cheapest middle
    }

    public static void main(String[] args) {
        MaximumPointsYouCanObtainFromCards s = new MaximumPointsYouCanObtainFromCards();
        System.out.println(s.maxScore(new int[]{1, 2, 3, 4, 5, 6, 1}, 3)); // 12
        System.out.println(s.maxScore(new int[]{2, 2, 2}, 2));             // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Reframe "take from ends" into "leave a contiguous middle of size n-k". Handle
   k == n (window size 0) separately to avoid an empty window. */
