/*
Problem 25: Count Number of Teams  [2-D Dynamic Programming | Medium]
LeetCode: 1395 - https://leetcode.com/problems/count-number-of-teams/

--- PROBLEM STATEMENT ---
There are n soldiers standing in a line, each with a distinct rating. You form a team of 3
soldiers by choosing indices i < j < k. The team is valid if the ratings are strictly
increasing (rating[i] < rating[j] < rating[k]) or strictly decreasing
(rating[i] > rating[j] > rating[k]). Return the number of valid teams you can form.

Constraints: n == rating.length; 3 <= n <= 1000; 1 <= rating[i] <= 1e5; all distinct.

Example:
  Input: rating = [2,5,3,4,1]
  Output: 3
  (Valid teams: [2,3,4], [5,4,1], [5,3,1])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every triple of indices i < j < k and check whether the three ratings are strictly
increasing or strictly decreasing, incrementing a counter for each valid team. That is
O(n^3) time with O(1) extra space. For n up to 1000 this is ~1e9 operations — borderline
too slow and the intended solution is faster.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix the middle soldier j and count how many soldiers to its left are smaller (lessLeft)
and larger (greaterLeft), and likewise to its right (lessRight, greaterRight). Increasing
teams through j are lessLeft * greaterRight, and decreasing teams are greaterLeft *
lessRight. Summing these products over every middle index j gives the total. Computing the
left/right counts per j is O(n), so overall it is O(n^2) time and O(1) space.
*/

class CountNumberOfTeams {
    public int numTeams(int[] rating) {
        int n = rating.length;
        int total = 0;

        for (int j = 0; j < n; j++) {        // j is the middle soldier
            int lessLeft = 0, greaterLeft = 0, lessRight = 0, greaterRight = 0;
            for (int i = 0; i < j; i++) {     // count soldiers on the left
                if (rating[i] < rating[j]) lessLeft++;
                else                        greaterLeft++;
            }
            for (int k = j + 1; k < n; k++) { // count soldiers on the right
                if (rating[k] < rating[j]) lessRight++;
                else                        greaterRight++;
            }
            // increasing: smaller-left * larger-right ; decreasing: larger-left * smaller-right
            total += lessLeft * greaterRight + greaterLeft * lessRight;
        }
        return total;
    }

    public static void main(String[] args) {
        CountNumberOfTeams sol = new CountNumberOfTeams();
        System.out.println(sol.numTeams(new int[]{2,5,3,4,1})); // 3
        System.out.println(sol.numTeams(new int[]{2,1,3}));     // 0
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1).
   TIPS/GOTCHAS: Fix the middle element and multiply directional counts; ratings are distinct so no equal-case handling. */
