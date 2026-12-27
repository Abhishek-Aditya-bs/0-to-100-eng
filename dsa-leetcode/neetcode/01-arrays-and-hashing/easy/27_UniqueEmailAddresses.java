/*
Problem 27: Unique Email Addresses  [Arrays & Hashing | Easy]
LeetCode: 929 - https://leetcode.com/problems/unique-email-addresses/

--- PROBLEM STATEMENT ---
Every valid email is "local@domain". Two normalization rules apply to the LOCAL name
only (everything before the '@'):
  - A '.' in the local name is ignored ("a.b" and "ab" deliver to the same address).
  - Everything from the first '+' onward in the local name is ignored ("a+x" -> "a").
The domain part is used as-is. Given a list of emails, return the number of distinct
addresses that actually receive mail after applying these rules.

Constraints:
  - 1 <= emails.length <= 100
  - 1 <= emails[i].length <= 100
  - Each email contains exactly one '@'; local and domain are non-empty; lowercase
    letters, '.', and '+' (local only) appear; the domain has no '+'.

Example:
  Input:  ["test.email+alex@leetcode.com",
           "test.e.mail+bob.cathy@leetcode.com",
           "testemail+david@lee.tcode.com"]
  Output: 2
  Explanation: The first two normalize to "testemail@leetcode.com"; the third normalizes
  to "testemail@lee.tcode.com", a different domain. So there are 2 distinct addresses.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to normalize every email into its canonical form and then compare each
normalized email against all previously normalized ones to detect duplicates, counting
only the new ones. The comparison step makes this O(n^2 * L) where L is email length,
because for each email we re-scan the list of already-seen addresses. It works but the
pairwise comparison is unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is to normalize each email and drop it into a HashSet, which dedups in
O(1) average per insert. For each email I split on '@', then on the local part I cut
everything from the first '+' and strip all '.' characters; I leave the domain unchanged,
recombine, and add to the set. The answer is the set's size. One pass, O(n * L) time to
build the canonical strings, and O(n * L) space for the set.
*/

import java.util.HashSet;
import java.util.Set;

class UniqueEmailAddresses {

    public int numUniqueEmails(String[] emails) {
        Set<String> seen = new HashSet<>(); // canonical addresses that receive mail

        for (String email : emails) {
            int at = email.indexOf('@');             // split point between local and domain
            String local = email.substring(0, at);   // part before '@' (gets normalized)
            String domain = email.substring(at);     // includes '@'; used verbatim

            // Rule: ignore everything from the first '+' onward in the local name.
            int plus = local.indexOf('+');
            if (plus != -1) {
                local = local.substring(0, plus);
            }

            // Rule: '.' in the local name is ignored entirely.
            local = local.replace(".", "");

            // Canonical address = cleaned local + original domain (which still has '@').
            seen.add(local + domain);
        }

        return seen.size(); // distinct addresses that actually receive mail
    }

    public static void main(String[] args) {
        UniqueEmailAddresses s = new UniqueEmailAddresses();
        System.out.println(s.numUniqueEmails(new String[]{
            "test.email+alex@leetcode.com",
            "test.e.mail+bob.cathy@leetcode.com",
            "testemail+david@lee.tcode.com"})); // 2
        System.out.println(s.numUniqueEmails(new String[]{
            "a@leetcode.com", "b@leetcode.com", "c@leetcode.com"})); // 3
    }
}

/* COMPLEXITY: Time O(n * L), Space O(n * L).  TIPS/GOTCHAS: Apply the '.' and '+' rules
   to the LOCAL part only; keep the domain (and its dots) untouched. */
