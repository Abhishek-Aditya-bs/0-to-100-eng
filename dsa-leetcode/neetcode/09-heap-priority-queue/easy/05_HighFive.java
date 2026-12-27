/*
Problem 05: High Five  [Heap / Priority Queue | Easy]
LeetCode: 1086 - https://leetcode.com/problems/high-five/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a list of the scores of different students, items, where items[i] = [IDi, scorei]
represents one score from a student with IDi, calculate each student's TOP FIVE
average. Return the answer as an array of pairs result, where result[j] = [IDj, topFiveAveragej]
represents the student with IDj and their top five average. Sort result by IDj in
INCREASING order. The top five average of a student is the average (using integer
division) of the student's top five scores.

Constraints:
  - 1 <= items.length <= 1000
  - items[i].length == 2
  - 1 <= IDi <= 1000
  - 0 <= scorei <= 100
  - For each IDi, there are AT LEAST five scores.

Example:
  Input:  items = [[1,91],[1,92],[2,93],[2,97],[1,60],[2,77],[1,65],[1,87],[1,100],[2,100],[2,76]]
  Output: [[1,87],[2,88]]
  Explanation: Student 1 top five: 91,92,60,65,87,100 -> top5 = 100,92,91,87,65 = 435/5 = 87.
               Student 2 top five: 93,97,77,100,76 -> 100,97,93,77,76 = 443/5 = 88 (88.6 -> 88).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea groups all scores per student into a list, then for each student
fully sorts their list in descending order and averages the first five entries.
If a student has s scores, sorting costs O(s log s); summed across students that is
O(n log n) in the worst case, plus O(n) grouping. It works but does more than
needed: we only want the top five, not a full sort, so per-student sorting is
slightly wasteful. Space is O(n) for the grouping.

--- OPTIMAL (how I'd explain it in an interview) ---
Per student I maintain a min-heap capped at size five: I push each score, and if the
heap exceeds five I pop the smallest, so the heap always holds that student's five
largest scores. Summing the five and dividing by five (integer division) gives the
top-five average in O(1) afterward. Using a TreeMap keyed by ID keeps students in
increasing ID order for free. Each push is O(log 5) = O(1), so total time is O(n log m)
dominated by the sorted map of m students; space is O(n).
*/

import java.util.PriorityQueue;
import java.util.TreeMap;

class HighFive {

    public int[][] highFive(int[][] items) {
        // TreeMap keyed by ID -> iterates IDs in increasing order automatically.
        // Each value is a min-heap capped at the student's top 5 scores.
        TreeMap<Integer, PriorityQueue<Integer>> byStudent = new TreeMap<>();

        for (int[] item : items) {
            int id = item[0], score = item[1];
            PriorityQueue<Integer> top5 =
                    byStudent.computeIfAbsent(id, x -> new PriorityQueue<>());
            top5.offer(score);
            if (top5.size() > 5) {
                top5.poll();          // drop the smallest, keep only the 5 highest
            }
        }

        int[][] result = new int[byStudent.size()][2];
        int i = 0;
        for (var entry : byStudent.entrySet()) {
            int sum = 0;
            for (int s : entry.getValue()) sum += s; // exactly 5 scores remain
            result[i][0] = entry.getKey();
            result[i][1] = sum / 5;                  // integer-division average
            i++;
        }
        return result;
    }

    public static void main(String[] args) {
        HighFive sol = new HighFive();
        int[][] items = {
                {1, 91}, {1, 92}, {2, 93}, {2, 97}, {1, 60}, {2, 77},
                {1, 65}, {1, 87}, {1, 100}, {2, 100}, {2, 76}
        };
        int[][] res = sol.highFive(items);
        for (int[] r : res) System.out.println("[" + r[0] + ", " + r[1] + "]"); // [1,87] [2,88]
    }
}

/* COMPLEXITY: Time O(n log m) (n scores, m students), Space O(n).
   TIPS/GOTCHAS: cap each student's MIN-heap at size 5 so it retains the top 5; use a
   TreeMap for free ID sorting; the average uses INTEGER division (88.6 -> 88). */
