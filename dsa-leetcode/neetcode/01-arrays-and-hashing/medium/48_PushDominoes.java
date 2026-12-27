/*
Problem 48: Push Dominoes  [Arrays & Hashing | Medium]
LeetCode: 838 - https://leetcode.com/problems/push-dominoes/

--- PROBLEM STATEMENT ---
There are n dominoes in a line. Initially some are pushed left ('L'), some right ('R'), and the
rest are upright ('.'). Each second, a domino being pushed pushes its adjacent standing neighbor in
the same direction. If a standing domino is pushed from both sides simultaneously, the forces cancel
and it stays upright. Given string dominoes, return the final state.
Constraints: n == dominoes.length; 1 <= n <= 10^5; dominoes[i] is 'L', 'R', or '.'.
Example: Input dominoes = ".L.R...LR..L.."  Output "LL.RR.LLRRLL.."

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate second by second: repeatedly scan the whole line, and for each upright domino apply the net
push from its immediate neighbors (a single neighbor force tips it, opposing forces cancel), writing
to a fresh copy so simultaneous updates don't interfere. Repeat until nothing changes. Each pass is
O(n) and it can take up to O(n) passes for a long run of dominoes, so worst case O(n^2). The repeated
full-line simulation is the inefficiency.

--- OPTIMAL (how I'd explain it in an interview) ---
Compute, for each position, the net force from the nearest 'R' on its left and nearest 'L' on its
right. Do a left-to-right pass adding a positive force that decays as you move away from an 'R'
(reset to 0 on an 'L'), and a right-to-left pass adding a negative force that decays away from an
'L' (reset on an 'R'). The sign of the summed force at each index decides its final state: positive
-> 'R', negative -> 'L', zero -> '.'. Two linear passes give O(n).
*/

class PushDominoes {

    public String pushDominoes(String dominoes) {
        int n = dominoes.length();
        int[] force = new int[n]; // positive = net rightward push, negative = net leftward push

        // Left-to-right: 'R' emits a strong rightward force that decays with distance; 'L' kills it.
        int f = 0;
        for (int i = 0; i < n; i++) {
            char c = dominoes.charAt(i);
            if (c == 'R') f = n;          // strongest possible rightward force
            else if (c == 'L') f = 0;     // a leftward domino blocks rightward propagation
            else f = Math.max(f - 1, 0);  // decay, never below 0
            force[i] += f;
        }

        // Right-to-left: 'L' emits a strong leftward (negative) force that decays; 'R' kills it.
        f = 0;
        for (int i = n - 1; i >= 0; i--) {
            char c = dominoes.charAt(i);
            if (c == 'L') f = n;
            else if (c == 'R') f = 0;
            else f = Math.max(f - 1, 0);
            force[i] -= f;                // subtract because this is leftward force
        }

        // Net force sign decides the final orientation
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            if (force[i] > 0) sb.append('R');
            else if (force[i] < 0) sb.append('L');
            else sb.append('.');          // balanced or untouched stays upright
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        PushDominoes sol = new PushDominoes();

        System.out.println(sol.pushDominoes(".L.R...LR..L..")); // "LL.RR.LLRRLL.."
        System.out.println(sol.pushDominoes("RR.L"));            // "RR.L"
    }
}

/* COMPLEXITY: Time O(n) (two linear passes), Space O(n) for the force array.
   TIPS/GOTCHAS: Model forces with decay instead of simulating second-by-second; equal opposing
   forces sum to 0 and correctly leave the domino upright. Reset force on the opposing letter. */
