/*
Problem 17: Bag of Tokens  [Two Pointers | Medium]
LeetCode: 948 - https://leetcode.com/problems/bag-of-tokens/

--- PROBLEM STATEMENT ---
You start with an initial power of power, an initial score of 0, and a bag of tokens where
tokens[i] is the value of the i-th token (0-indexed). Your goal is to MAXIMIZE your total score
by strategically playing the tokens. In one move you may play an UNPLAYED token in one of two
ways:
  - FACE-UP: if your current power is at least tokens[i], you may spend tokens[i] power to GAIN 1 score.
  - FACE-DOWN: if your current score is at least 1, you may lose 1 score to GAIN tokens[i] power.
Each token may be played at most once and in only one of the two ways. Return the maximum
possible score you can achieve.

Key constraints:
  - 0 <= tokens.length <= 1000
  - 0 <= tokens[i], power < 10^4

Example:
  Input:  tokens = [100,200,300,400], power = 200
  Output: 2
  Explanation: Play token 0 face-up (power 200->100, score 1), token 3 face-down (power 100->500,
  score 0), token 1 face-up (power 500->300, score 1), token 2 face-up (power 300->0, score 2).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every ordering and every face-up/face-down choice for each token,
exploring the decision tree to find the max score. With up to 2 choices per token and arbitrary
ordering, this is exponential. We need a greedy ordering that lets us decide each token in O(1).

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: to gain score cheaply we should spend our SMALLEST tokens face-up, and when we run
out of power we should sacrifice score by playing the LARGEST token face-down to recharge a lot
of power. So sort tokens and use two pointers: lo (smallest) and hi (largest). While we can,
play tokens[lo] face-up (power -= tokens[lo], score++) and advance lo. If we can't afford lo but
score > 0 AND there are still at least two tokens between the pointers worth converting, play
tokens[hi] face-down (power += tokens[hi], score--) and move hi. Track the max score seen.
O(n log n) for the sort, O(n) for the sweep.
*/

import java.util.Arrays;

class BagOfTokens {

    public int bagOfTokensScore(int[] tokens, int power) {
        Arrays.sort(tokens);                       // smallest first, largest last
        int lo = 0, hi = tokens.length - 1;        // two pointers
        int score = 0, best = 0;

        while (lo <= hi) {
            if (power >= tokens[lo]) {
                // afford the cheapest token face-up: spend power, gain score
                power -= tokens[lo];
                score++;
                lo++;
                best = Math.max(best, score);      // record best score reached
            } else if (score > 0 && lo < hi) {
                // can't afford cheapest, but we have score and >=2 tokens left:
                // sacrifice 1 score on the priciest token to regain a lot of power
                power += tokens[hi];
                score--;
                hi--;
            } else {
                break;                             // stuck: no affordable token and can't trade
            }
        }
        return best;
    }

    public static void main(String[] args) {
        BagOfTokens sol = new BagOfTokens();

        System.out.println(sol.bagOfTokensScore(new int[]{100}, 50));                 // 0
        System.out.println(sol.bagOfTokensScore(new int[]{200, 100}, 150));           // 1
        System.out.println(sol.bagOfTokensScore(new int[]{100, 200, 300, 400}, 200)); // 2
    }
}

/* COMPLEXITY: Time O(n log n) (sort), Space O(1) extra.
   TIPS/GOTCHAS: Only trade score-for-power when score > 0 AND lo < hi (otherwise trading the
   last token is pointless). Track the running MAX score, since the final score may dip after a trade. */
