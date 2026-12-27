/*
Problem 12: Restore IP Addresses  [Backtracking | Medium]
LeetCode: 93 - https://leetcode.com/problems/restore-ip-addresses/

--- PROBLEM STATEMENT ---
A valid IP address consists of exactly four integers separated by single dots.
Each integer is between 0 and 255 (inclusive) and cannot have leading zeros.
Given a string s containing only digits, return all possible valid IP addresses
that can be formed by inserting dots into s. You may not reorder or remove any
digits.

Constraints:
- 1 <= s.length <= 20
- s consists of digits only.

Example:
  Input:  s = "25525511135"
  Output: ["255.255.11.135", "255.255.111.35"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to place three dots at all possible positions in the
string and, for each placement, split the string into four parts and validate
each part (numeric range 0-255, no leading zeros). With up to 20 characters
there are C(n-1, 3) dot placements, and each candidate costs O(n) to validate.
This works but examines many obviously-invalid placements (e.g. a segment of
four digits) before rejecting them.

--- OPTIMAL (how I'd explain it in an interview) ---
Use backtracking that builds the address segment by segment. For each of the
four segments, try a length of 1, 2, or 3 digits, immediately rejecting any
candidate that has a leading zero or exceeds 255. This prunes bad branches early
rather than building full strings first. We also prune on length feasibility:
the number of remaining digits must be enough for the remaining segments but not
too many (each segment takes 1-3 digits). When four valid segments exactly
consume the string, record the joined address.
*/

import java.util.ArrayList;
import java.util.List;

class RestoreIPAddresses {

    public List<String> restoreIpAddresses(String s) {
        List<String> result = new ArrayList<>();
        // Quick reject: fewer than 4 or more than 12 digits can never form an IP
        if (s.length() < 4 || s.length() > 12) return result;
        backtrack(s, 0, 0, new StringBuilder(), result);
        return result;
    }

    // start = index into s, seg = how many segments placed so far
    private void backtrack(String s, int start, int seg, StringBuilder sb, List<String> result) {
        // Base case: 4 segments placed AND all characters consumed
        if (seg == 4) {
            if (start == s.length()) {
                result.add(sb.substring(0, sb.length() - 1)); // drop trailing dot
            }
            return;
        }
        // Try segment lengths 1..3
        for (int len = 1; len <= 3 && start + len <= s.length(); len++) {
            String part = s.substring(start, start + len);
            // Reject leading zero (e.g. "01") and values > 255
            if ((part.length() > 1 && part.charAt(0) == '0') || Integer.parseInt(part) > 255) {
                continue;
            }
            int before = sb.length();
            sb.append(part).append('.');             // choose this segment
            backtrack(s, start + len, seg + 1, sb, result); // explore next segment
            sb.setLength(before);                    // un-choose (backtrack)
        }
    }

    public static void main(String[] args) {
        RestoreIPAddresses sol = new RestoreIPAddresses();
        System.out.println("25525511135 -> " + sol.restoreIpAddresses("25525511135"));
        System.out.println("0000        -> " + sol.restoreIpAddresses("0000"));   // [0.0.0.0]
        System.out.println("101023      -> " + sol.restoreIpAddresses("101023"));
    }
}

/* COMPLEXITY: Time O(1) effectively (bounded: 3^3 = 27 segment-length combos, n<=12), Space O(1) aside from output.
   TIPS/GOTCHAS: Watch leading zeros ("0" alone is valid, "01" is not) and the exact length match (start == s.length()). */
