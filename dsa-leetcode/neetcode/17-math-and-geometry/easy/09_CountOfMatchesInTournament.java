/*
Problem 09: Count of Matches in Tournament  [Math & Geometry | Easy]
LeetCode: 1688 - https://leetcode.com/problems/count-of-matches-in-tournament/

--- PROBLEM STATEMENT ---
You are given an integer n, the number of teams in a tournament with these rules:
- If the current number of teams is even, each team is paired up; n/2 matches are played and
  n/2 teams advance to the next round.
- If the current number of teams is odd, one team randomly advances (a bye) and the rest pair
  up: (n-1)/2 matches are played and (n-1)/2 + 1 teams advance.
Return the total number of matches played until a single winner remains.
Constraints: 1 <= n <= 200.

Example:
  Input:  n = 7
  Output: 6   (7 -> 3 matches +1 bye -> 4 -> 2 matches -> 2 -> 1 match -> 1; 3+2+1 = 6)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate round by round: while more than one team remains, add floor(n/2) matches to the
total and advance ceil(n/2) teams (the loser of each match is out, byes carry over). Continue
until one team is left. This is correct and runs in O(log n) rounds, which is already efficient,
but there is an even simpler insight.

--- OPTIMAL (how I'd explain it in an interview) ---
Every match eliminates exactly one team, and the tournament ends when only one of the n teams
remains. Therefore exactly n - 1 teams must be eliminated, which means exactly n - 1 matches
are played, regardless of the even/odd byes. So the answer is simply n - 1 in O(1) time. I'll
show this closed form (and mention the simulation as the intuition behind it).
*/

class CountOfMatchesInTournament {

    static int numberOfMatches(int n) {
        // Each match eliminates one team; n teams -> n-1 eliminations -> n-1 matches.
        return n - 1;
    }

    public static void main(String[] args) {
        System.out.println(numberOfMatches(7));   // 6
        System.out.println(numberOfMatches(14));  // 13
        System.out.println(numberOfMatches(1));   // 0
    }
}

/* COMPLEXITY: Time O(1), Space O(1).
   TIPS/GOTCHAS: The "one elimination per match" argument makes the even/odd bye rules
   irrelevant - answer is always n-1. Don't over-engineer the simulation. */
