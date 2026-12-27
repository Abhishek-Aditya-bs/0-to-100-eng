/*
Problem 69: Number of Students Unable to Eat Lunch  [Arrays & Hashing | Easy]
LeetCode: 1700 - https://leetcode.com/problems/number-of-students-unable-to-eat-lunch/

--- PROBLEM STATEMENT ---
Students stand in a queue; sandwiches sit in a stack. Each value is 0 (circular) or 1
(square). students[i] is the preference of the i-th student in the queue (front = index 0).
sandwiches[j] is the type on top of the stack at position j (top = index 0). Repeatedly:
if the front student wants the top sandwich, they take it and both leave; otherwise the
student goes to the back of the queue. This stops when no remaining student wants the
current top sandwich. Return the number of students unable to eat.

Constraints:
  - 1 <= students.length, sandwiches.length <= 100
  - students.length == sandwiches.length
  - students[i], sandwiches[j] are 0 or 1.

Example:
  Input:  students = [1,1,1,0,0,1], sandwiches = [1,0,0,0,1,1]
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Literally simulate with an actual queue and stack. Peek the front student and top
sandwich; if they match, pop both, else rotate the student to the back. Stop when a full
rotation passes with nobody taking the top sandwich. This works but the rotations make
the worst case O(n^2) time and O(n) space, and detecting the "full rotation with no
match" termination condition is fiddly.

--- OPTIMAL (how I'd explain it in an interview) ---
The queue order doesn't actually matter - only how many students of each type remain.
Count how many want type 0 and how many want type 1. Process the sandwich stack top to
bottom: for each sandwich, if at least one student of that type remains, decrement that
count (a student eats); otherwise the top sandwich is wanted by nobody and the process
halts. The number left unable to eat is whatever students remain when we stop. This is
O(n) time and O(1) space.
*/

class NumberOfStudentsUnableToEatLunch {

    public int countStudents(int[] students, int[] sandwiches) {
        // Count students by preference; queue order is irrelevant to the outcome.
        int[] want = new int[2]; // want[0] = circular fans, want[1] = square fans.
        for (int s : students) want[s]++;

        // Consume sandwiches from the top of the stack in order.
        for (int sw : sandwiches) {
            if (want[sw] == 0) {
                // No remaining student wants this top sandwich -> everyone left is stuck.
                return want[0] + want[1];
            }
            want[sw]--; // A matching student takes it and leaves.
        }
        return 0; // Stack emptied -> all students ate.
    }

    public static void main(String[] args) {
        NumberOfStudentsUnableToEatLunch sol = new NumberOfStudentsUnableToEatLunch();
        System.out.println(sol.countStudents(
                new int[]{1, 1, 0, 0}, new int[]{0, 1, 0, 1})); // 0
        System.out.println(sol.countStudents(
                new int[]{1, 1, 1, 0, 0, 1}, new int[]{1, 0, 0, 0, 1, 1})); // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Insight is that FIFO rotation never changes the
   multiset of remaining preferences; you stall the instant nobody wants the current top sandwich. */
