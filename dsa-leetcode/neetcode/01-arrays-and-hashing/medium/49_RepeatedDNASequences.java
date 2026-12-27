/*
Problem 49: Repeated DNA Sequences  [Arrays & Hashing | Medium]
LeetCode: 187 - https://leetcode.com/problems/repeated-dna-sequences/

--- PROBLEM STATEMENT ---
The DNA sequence is a string over 'A', 'C', 'G', 'T'. Given a string s, return ALL the 10-letter-long
substrings (sequences) that occur MORE THAN ONCE in the DNA molecule. You may return the answer in
any order; each repeated sequence appears once in the output.
Constraints: 1 <= s.length <= 10^5; s[i] is one of 'A', 'C', 'G', 'T'.
Example: Input s = "AAAAACCCCCAAAAACCCCCCAAAAAGGGTTT"  Output ["AAAAACCCCC","CCCCCAAAAA"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every starting index, take the 10-character substring, then compare it against every other
10-character substring to count occurrences, collecting those that appear more than once. There are
O(n) windows and comparing each to all others is O(n) comparisons of length-10 strings, giving roughly
O(n^2) work. For n up to 10^5 that is far too slow; the repeated pairwise comparison is the waste.

--- OPTIMAL (how I'd explain it in an interview) ---
Slide a window of length 10 across s and use a hash set to remember which 10-mers we have already
seen; the first time a 10-mer is seen a second time, add it to a result set (a set avoids duplicates
in the output). This is O(n) windows with O(1) average set operations. A common space optimization
encodes each base in 2 bits and rolls a 20-bit integer key as the window slides, but hashing the
substring directly is clean and sufficient here.
*/

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class RepeatedDNASequences {

    public List<String> findRepeatedDnaSequences(String s) {
        List<String> result = new ArrayList<>();
        if (s.length() < 10) return result; // no 10-mer exists

        Set<String> seenOnce = new HashSet<>();   // 10-mers encountered at least once
        Set<String> addedToResult = new HashSet<>(); // 10-mers already placed in the answer

        // Each window of length 10 starts at i in [0, n-10]
        for (int i = 0; i + 10 <= s.length(); i++) {
            String tenMer = s.substring(i, i + 10);
            if (!seenOnce.add(tenMer)) {          // add() returns false => already present => repeat
                if (addedToResult.add(tenMer)) {  // record only on first detection of the repeat
                    result.add(tenMer);
                }
            }
        }
        return result;
    }

    public static void main(String[] args) {
        RepeatedDNASequences sol = new RepeatedDNASequences();

        System.out.println(sol.findRepeatedDnaSequences("AAAAACCCCCAAAAACCCCCCAAAAAGGGTTT"));
        // [AAAAACCCCC, CCCCCAAAAA]
        System.out.println(sol.findRepeatedDnaSequences("AAAAAAAAAAAAA")); // [AAAAAAAAAA]
    }
}

/* COMPLEXITY: Time O(n) windows (each substring of fixed length 10 is O(1) amortized), Space O(n)
   for the sets.  TIPS/GOTCHAS: Use a second set to dedupe the output so a 10-mer seen 3+ times is
   reported once; guard s.length() < 10. For tight memory, encode each base in 2 bits into a rolling int. */
