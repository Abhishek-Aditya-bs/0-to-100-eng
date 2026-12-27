/*
Problem 25: Accounts Merge  [Graphs | Medium]
LeetCode: 721 - https://leetcode.com/problems/accounts-merge/

--- PROBLEM STATEMENT ---
You are given a list accounts where accounts[i] is a list whose first element is a name and
the remaining elements are emails. Two accounts belong to the same person if they share at
least one common email (names may repeat across different people; a single person may have
emails in multiple accounts). Merge the accounts: each merged account is [name, sorted
emails...]. Return the merged accounts in any order; emails within each must be sorted.
Constraints: 1 <= accounts.length <= 1000; 1 <= account length <= 10; emails are lowercase
letters and at most one '@'.

Example:
  Input: accounts = [["John","a@x.com","b@x.com"],["John","b@x.com","c@x.com"],["Mary","d@x.com"]]
  Output: [["John","a@x.com","b@x.com","c@x.com"],["Mary","d@x.com"]]
  (First two Johns share b@x.com so they merge; Mary is separate.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly compare every pair of accounts; if they share any email, merge their email sets
into one and restart, looping until a full pass makes no merge. Each pass is O(A^2 * E) for
A accounts and E emails per account, and we may need many passes, so it is roughly
O(A^3 * E) in the worst case. Space is O(A*E). It is correct but does lots of redundant
set-intersection work.

--- OPTIMAL (how I'd explain it in an interview) ---
Treat emails as graph nodes. Within each account, union all its emails together (they
belong to the same person), using a map from email->account-name to keep the owner. Then
every connected component of emails is one person. After all unions, group emails by their
DSU root, sort each group, prepend the owner's name, and emit. This is ~O(N log N) dominated
by sorting (N = total emails), with O(N) space for the union-find and maps.
*/

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class AccountsMerge {
    private Map<String, String> parent = new HashMap<>(); // email -> parent email (DSU)

    public List<List<String>> accountsMerge(List<List<String>> accounts) {
        Map<String, String> emailToName = new HashMap<>(); // email -> owner name

        // Step 1: union all emails inside each account; record each email's owner
        for (List<String> acc : accounts) {
            String name = acc.get(0);
            String first = acc.get(1);
            parent.putIfAbsent(first, first);
            for (int i = 1; i < acc.size(); i++) {
                String email = acc.get(i);
                parent.putIfAbsent(email, email);
                emailToName.put(email, name);
                union(first, email); // tie every email to the account's first email
            }
        }

        // Step 2: group emails by their DSU root
        Map<String, List<String>> components = new HashMap<>();
        for (String email : parent.keySet()) {
            String root = find(email);
            components.computeIfAbsent(root, k -> new ArrayList<>()).add(email);
        }

        // Step 3: build result -> [name, sorted emails...]
        List<List<String>> result = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : components.entrySet()) {
            List<String> emails = e.getValue();
            Collections.sort(emails);
            List<String> merged = new ArrayList<>();
            merged.add(emailToName.get(e.getKey())); // owner name from the root email
            merged.addAll(emails);
            result.add(merged);
        }
        return result;
    }

    private String find(String x) {
        while (!parent.get(x).equals(x)) {
            parent.put(x, parent.get(parent.get(x))); // path compression
            x = parent.get(x);
        }
        return x;
    }

    private void union(String a, String b) {
        parent.put(find(a), find(b));
    }

    public static void main(String[] args) {
        AccountsMerge sol = new AccountsMerge();
        List<List<String>> accounts = new ArrayList<>();
        accounts.add(List.of("John", "a@x.com", "b@x.com"));
        accounts.add(List.of("John", "b@x.com", "c@x.com"));
        accounts.add(List.of("Mary", "d@x.com"));
        System.out.println(sol.accountsMerge(accounts));
        // expected (order may vary): [[John, a@x.com, b@x.com, c@x.com], [Mary, d@x.com]]
    }
}

/* COMPLEXITY: Time O(N log N) (N = total emails, dominated by sorting), Space O(N).
   TIPS/GOTCHAS: Union by emails not by accounts. Same name can belong to different people,
   so never merge on name. Emails in each output group MUST be sorted. */
