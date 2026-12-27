/*
Problem 40: Reveal Cards In Increasing Order  [Greedy | Medium]
LeetCode: 950 - https://leetcode.com/problems/reveal-cards-in-increasing-order/

--- PROBLEM STATEMENT ---
You are given an integer array deck. There is a deck of cards where every card has a unique
integer. You can order the deck in any way you want initially. You will then reveal the cards
in the following way until all cards are revealed:
1. Take the top card of the deck, reveal it, and take it out of the deck.
2. If there are still cards in the deck, put the next top card of the deck to the bottom.
3. If there are still unrevealed cards, go back to step 1; otherwise stop.
Return an ordering of the deck that would reveal the cards in INCREASING order.
The first entry in the answer is the top of the deck.

Constraints:
- 1 <= deck.length <= 1000
- 1 <= deck[i] <= 10^6
- All values in deck are unique.

Example:
Input: deck = [17,13,11,2,3,5,7]
Output: [2,13,3,11,5,17,7]
Explanation: Following the reveal process on this output produces 2,3,5,7,11,13,17 (increasing).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try to brute-force a permutation and simulate the reveal process to check it produces
increasing order, but the number of permutations is factorial-large. Even smarter search is
unnecessary because the reveal process is deterministic and reversible.

--- OPTIMAL (how I'd explain it in an interview) ---
Simulate the reveal process to find WHICH position each sorted value lands in. Sort the deck
ascending; the smallest value must be revealed first, the next-smallest second, and so on. Keep a
queue of the empty result indices 0..n-1. Mimic the process: pop an index from the queue front
(that slot gets the next smallest card), then move the next index from front to back (mimicking
"put the next top card to the bottom"). Assign sorted values in this order. O(n log n) for sort
plus O(n) simulation.
*/

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;

class RevealCardsInIncreasingOrder {

    public int[] deckRevealedIncreasing(int[] deck) {
        int n = deck.length;
        Arrays.sort(deck); // smallest card is revealed first

        // Queue of available result-array indices in their natural 0..n-1 order.
        Queue<Integer> indices = new ArrayDeque<>();
        for (int i = 0; i < n; i++) indices.add(i);

        int[] result = new int[n];
        for (int card : deck) {
            // Next smallest card goes to the slot currently on top.
            int top = indices.poll();
            result[top] = card;
            // Mimic moving the next top card to the bottom of the deck.
            if (!indices.isEmpty()) {
                indices.add(indices.poll());
            }
        }
        return result;
    }

    public static void main(String[] args) {
        RevealCardsInIncreasingOrder sol = new RevealCardsInIncreasingOrder();
        System.out.println(Arrays.toString(
                sol.deckRevealedIncreasing(new int[]{17, 13, 11, 2, 3, 5, 7}))); // [2, 13, 3, 11, 5, 17, 7]
        System.out.println(Arrays.toString(
                sol.deckRevealedIncreasing(new int[]{1, 1000}))); // [1, 1000]
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(n) for the index queue + result.
   TIPS/GOTCHAS: Simulate the reveal on INDICES, not values: poll a slot, then rotate the next slot
   to the back. Assign sorted values into the slots in that polled order. */
