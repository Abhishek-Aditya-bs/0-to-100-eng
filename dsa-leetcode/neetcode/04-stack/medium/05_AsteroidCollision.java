/*
Problem 05: Asteroid Collision  [Stack | Medium]
LeetCode: 735 - https://leetcode.com/problems/asteroid-collision/

--- PROBLEM STATEMENT ---
We are given an array asteroids of integers representing asteroids in a row. The
absolute value is the size and the sign is the direction (positive = moving right,
negative = moving left). All asteroids move at the same speed. Two asteroids collide
only if one moves right (+) and a later one moves left (-) - i.e. a positive
immediately to the left of a negative. On collision the smaller explodes; if equal,
both explode. Asteroids moving the same direction, or apart (- then +), never meet.
Return the state of the asteroids after all collisions.
Constraints: 2 <= asteroids.length <= 10^4; -1000 <= asteroids[i] <= 1000; asteroids[i] != 0.

Example:
  Input:  asteroids = [5,10,-5]
  Output: [5,10]   (10 and -5 collide, -5 explodes; 5 and 10 both move right)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan the array looking for an adjacent (positive, negative) pair, resolve
that one collision by removing the destroyed asteroid(s), then restart the scan
because removals can create new adjacencies. Each pass is O(n) and we may need O(n)
passes, giving O(n^2) time.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a stack of surviving asteroids. Iterate left to right. A right-moving (+)
asteroid never collides with what's already there, so just push it. For a left-moving
(-) asteroid, it collides with positive asteroids on top of the stack: pop while the
top is positive and smaller (loser explodes); if the top equals it, both explode;
if a larger positive survives, the current one explodes. If the stack top is not a
right-mover, the current left-mover survives and is pushed. One pass, O(n).
*/

import java.util.Deque;
import java.util.ArrayDeque;

class AsteroidCollision {

    public int[] asteroidCollision(int[] asteroids) {
        Deque<Integer> stack = new ArrayDeque<>(); // surviving asteroids, in order
        for (int a : asteroids) {
            boolean alive = true; // does the current asteroid survive?
            // collision happens only when current moves left AND top moves right
            while (alive && a < 0 && !stack.isEmpty() && stack.peek() > 0) {
                int top = stack.peek();
                if (top < -a) {
                    // top (right-mover) is smaller -> it explodes; current keeps going
                    stack.pop();
                } else if (top == -a) {
                    // equal sizes -> both explode
                    stack.pop();
                    alive = false;
                } else {
                    // top is bigger -> current (left-mover) explodes
                    alive = false;
                }
            }
            if (alive) stack.push(a); // no collision or it survived all collisions
        }
        // build result; stack stores bottom..top, but ArrayDeque iterates top..bottom
        int[] res = new int[stack.size()];
        for (int i = res.length - 1; i >= 0; i--) res[i] = stack.pop();
        return res;
    }

    public static void main(String[] args) {
        AsteroidCollision s = new AsteroidCollision();
        System.out.println(java.util.Arrays.toString(s.asteroidCollision(new int[]{5,10,-5})));  // [5, 10]
        System.out.println(java.util.Arrays.toString(s.asteroidCollision(new int[]{8,-8})));      // []
        System.out.println(java.util.Arrays.toString(s.asteroidCollision(new int[]{10,2,-5})));   // [10]
    }
}

/* COMPLEXITY: Time O(n) - each asteroid pushed/popped at most once. Space O(n).
   TIPS/GOTCHAS: Compare against -a (the negative's size); collisions occur ONLY for
   (top>0, current<0). When filling the result, pop from top so indices end up correct. */
