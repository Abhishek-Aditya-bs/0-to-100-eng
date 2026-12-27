/*
Problem 02: String Compression  [Two Pointers | Medium]
LeetCode: 443 - https://leetcode.com/problems/string-compression/

--- PROBLEM STATEMENT ---
Given an array of characters chars, compress it IN PLACE. For each group of
consecutive repeating characters: if the group length is 1, keep just that char;
otherwise append the char followed by its group length written as separate digit
characters (e.g. 12 -> '1','2'). The compressed result must be written into the
beginning of chars. Return the new length. Do this with O(1) extra space.

Constraints:
  1 <= chars.length <= 2000
  chars[i] is a lowercase/uppercase letter, digit, or symbol

Example:
  Input:  chars = ['a','a','b','b','c','c','c']
  Output: 6, and the first 6 chars become ['a','2','b','2','c','3']

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach builds the compressed answer in a separate StringBuilder by
counting runs, then copies it back into chars. That is simple and O(n) time, but it
uses O(n) extra space, violating the in-place / O(1) extra space requirement. The
follow-up specifically asks us to avoid the auxiliary buffer.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers over the same array: a read pointer scanning groups and a write
pointer that overwrites from the front. For each run, count consecutive equal chars,
write the char at the write pointer, and if the count > 1 write its decimal digits.
Because the compressed form is never longer than the original at the write position,
overwriting in place is always safe. One pass, O(1) extra space.
*/

class StringCompression {

    public int compress(char[] chars) {
        int write = 0;          // where we write next in the compressed prefix
        int read = 0;           // scans groups of identical characters
        while (read < chars.length) {
            char cur = chars[read];
            int count = 0;
            // count the length of this run of identical characters
            while (read < chars.length && chars[read] == cur) {
                read++;
                count++;
            }
            chars[write++] = cur;          // always write the character itself
            if (count > 1) {               // only write the count if group > 1
                // append each digit of count in order (e.g. 123 -> '1','2','3')
                for (char digit : Integer.toString(count).toCharArray()) {
                    chars[write++] = digit;
                }
            }
        }
        return write; // new length of compressed content
    }

    public static void main(String[] args) {
        StringCompression sol = new StringCompression();
        char[] a = {'a', 'a', 'b', 'b', 'c', 'c', 'c'};
        int len = sol.compress(a);
        System.out.println(len + " -> " + new String(a, 0, len)); // 6 -> a2b2c3

        char[] b = {'a'};
        int len2 = sol.compress(b);
        System.out.println(len2 + " -> " + new String(b, 0, len2)); // 1 -> a

        char[] c = {'a', 'b', 'b', 'b', 'b', 'b', 'b', 'b', 'b', 'b', 'b', 'b', 'b'};
        int len3 = sol.compress(c);
        System.out.println(len3 + " -> " + new String(c, 0, len3)); // 4 -> ab12
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (in place).
   TIPS/GOTCHAS: Count > 1 only writes the number; multi-digit counts are written as
   separate digit chars. The write pointer never overtakes read, so overwriting is safe. */
