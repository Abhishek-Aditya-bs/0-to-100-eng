/*
Problem 01: Adding Spaces to a String  [Two Pointers | Medium]
LeetCode: 2109 - https://leetcode.com/problems/adding-spaces-to-a-string/

--- PROBLEM STATEMENT ---
Given a 0-indexed string s and a 0-indexed integer array spaces describing the
indices where spaces should be inserted. A space is inserted BEFORE the character
at each given index. The indices refer to the ORIGINAL string (ignore any inserted
spaces). Values in spaces are strictly increasing. Return the modified string.

Constraints:
  1 <= s.length <= 3 * 10^5
  s consists of lowercase/uppercase English letters
  1 <= spaces.length <= 3 * 10^5
  0 <= spaces[i] <= s.length - 1, strictly increasing

Example:
  Input:  s = "LeetcodeHelpsMeLearn", spaces = [8, 13, 15]
  Output: "Leetcode Helps Me Learn"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to repeatedly insert a space into the string at each index in
spaces. But each insertion into an immutable String (or even a char array shift)
costs O(n), and after each insertion all later target indices shift by one, forcing
bookkeeping. Doing n insertions each O(n) gives O(n * m) time which is too slow for
3*10^5 sized inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers: one walking every character of s, and one walking the spaces array.
Append characters one by one into a StringBuilder; whenever the current character
index equals the next pending space index, append a ' ' first, then the character,
and advance the space pointer. Because spaces is sorted and we never re-scan, this is
a single O(n + m) pass. The StringBuilder avoids repeated O(n) string allocations.
*/

class AddingSpacesToAString {

    public String addSpaces(String s, int[] spaces) {
        StringBuilder sb = new StringBuilder(s.length() + spaces.length); // preallocate capacity
        int sp = 0; // pointer into spaces array
        for (int i = 0; i < s.length(); i++) {
            // if this index is the next place a space belongs, insert it BEFORE the char
            if (sp < spaces.length && i == spaces[sp]) {
                sb.append(' ');
                sp++; // move to next pending space index
            }
            sb.append(s.charAt(i)); // always append the current character
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        AddingSpacesToAString sol = new AddingSpacesToAString();
        System.out.println(sol.addSpaces("LeetcodeHelpsMeLearn", new int[]{8, 13, 15}));
        // Expected: "Leetcode Helps Me Learn"
        System.out.println("\"" + sol.addSpaces("icodeinpython", new int[]{1, 5, 7, 9}) + "\"");
        // Expected: "i code in py thon"
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n + m) for the output builder.
   TIPS/GOTCHAS: Space goes BEFORE the char; indices are in the ORIGINAL string so no
   shifting needed. Guard sp < spaces.length before reading spaces[sp]. */
