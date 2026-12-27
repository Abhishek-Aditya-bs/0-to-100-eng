# Pattern 04: Aho-Corasick & Suffix Automaton (SAM)

Advanced string algorithms manage multiple dictionary patterns or all $O(N^2)$ substrings in strict **linear time and memory**.

---

# Part 1: Aho-Corasick Automaton

## 1. First-Principles Intuition

### The Problem
Given a dictionary of $K$ patterns $\{P_1, P_2, \dots, P_k\}$ of total length $L = \sum |P_i|$, and a target text $T$ of length $M$, find all occurrences of all patterns in $T$.

| Algorithm | Preprocessing Time | Search Time | Notes |
|---|---|---|---|
| **Repeated KMP** | $O(L)$ | $O(K \cdot M)$ | Inefficient when $K$ is large |
| **Rabin-Karp Multi-Hash** | $O(L)$ | $O(M \cdot K)$ worst case | Hash collisions, poor scaling |
| **Aho-Corasick Automaton** | **$O(L \cdot \Sigma)$** | **$O(M + \text{matches})$** | Exact linear streaming matching |

### Concept: Trie + KMP Failure Links
Aho-Corasick builds a Trie over the dictionary words and supplements it with **Failure Links** (computed via BFS):
- **Failure Link (`fail`)**: Points to the longest proper suffix of the current node's string that is also present as a prefix in the Trie.
- **Dictionary / Output Link**: Fast shortcut directly to the nearest ancestor node representing a complete matching pattern.

```
Dictionary: ["he", "she", "his", "hers"]

                       [0: Root]
                      /         \
                  (h)/           \(s)
                    v             v
                  [1: "h"]      [4: "s"]
                 /       \         \
             (e)/         \(i)      \(h)
               v           v         v
         [2: "he"]*     [6: "hi"]  [5: "sh"]
             /             \         \
         (r)/               \(s)      \(e)
           v                 v         v
       [3: "her"]         [7: "his"]* [2: "she"]*
           /
       (s)/
         v
     [8: "hers"]*

Legend:
- Solid lines: Trie transitions
- Dashed fail links:
    fail("sh") -> "h" (node 1)
    fail("she") -> "he" (node 2)  [Matches "he" as suffix of "she"!]
    fail("his") -> "s" (node 4)
```

---

## 2. Construction Algorithm (BFS)

1. **Root & Depth 1**: For all depth-1 nodes, set their `fail = root`. Enqueue them into BFS queue.
2. **BFS Expansion**: For current node $u$ and character $c$:
   - If child $v = \text{next}[u][c]$ exists:
     - Find longest suffix: walk `f = fail[u]`. While `f != root` and `next[f][c] == null`, set `f = fail[f]`.
     - Set $\text{fail}[v] = \text{next}[f][c]$ (or `root` if none exists).
     - Merge output list: copy matched patterns from $\text{fail}[v]$.
     - Enqueue $v$.
   - If child does not exist, set $\text{next}[u][c] = \text{next}[\text{fail}[u]][c]$ (**Trie-graph optimization**).

---

## 3. Production-Grade Java Implementation

```java
package patterns.strings;

import java.util.*;

public class AhoCorasick {
    private static final int ALPHABET_SIZE = 26;

    public static class Node {
        public Node[] next = new Node[ALPHABET_SIZE];
        public Node fail;
        public List<Integer> matchedPatternIndices = new ArrayList<>();
        public int id;
    }

    private final Node root;
    private final List<String> patterns;

    public AhoCorasick() {
        this.root = new Node();
        this.patterns = new ArrayList<>();
    }

    public void insert(String pattern) {
        int patternIndex = patterns.size();
        patterns.add(pattern);

        Node curr = root;
        for (char ch : pattern.toCharArray()) {
            int c = ch - 'a';
            if (curr.next[c] == null) {
                curr.next[c] = new Node();
            }
            curr = curr.next[c];
        }
        curr.matchedPatternIndices.add(patternIndex);
    }

    public void buildFailureLinks() {
        Queue<Node> queue = new LinkedList<>();

        // Level 1 nodes have fail link pointing to root
        for (int c = 0; c < ALPHABET_SIZE; c++) {
            if (root.next[c] != null) {
                root.next[c].fail = root;
                queue.offer(root.next[c]);
            } else {
                root.next[c] = root; // Optimization: self-loop on root
            }
        }

        while (!queue.isEmpty()) {
            Node curr = queue.poll();

            for (int c = 0; c < ALPHABET_SIZE; c++) {
                Node child = curr.next[c];
                if (child != null) {
                    // Follow fail links to find failure target
                    Node fallback = curr.fail;
                    while (fallback != root && fallback.next[c] == null) {
                        fallback = fallback.fail;
                    }
                    if (fallback.next[c] != null && fallback.next[c] != child) {
                        child.fail = fallback.next[c];
                    } else {
                        child.fail = root;
                    }

                    // Inherit matched pattern outputs from fail target
                    child.matchedPatternIndices.addAll(child.fail.matchedPatternIndices);
                    queue.offer(child);
                } else {
                    // Trie Graph shortcut: directly point null transitions to fail state's next[c]
                    curr.next[c] = curr.fail.next[c];
                }
            }
        }
    }

    /**
     * Searches all occurrences of dictionary patterns in text T.
     * Returns map: Pattern Index -> List of End Positions.
     */
    public Map<Integer, List<Integer>> search(String text) {
        Map<Integer, List<Integer>> matches = new HashMap<>();
        for (int i = 0; i < patterns.size(); i++) {
            matches.put(i, new ArrayList<>());
        }

        Node curr = root;
        for (int i = 0; i < text.length(); i++) {
            int c = text.charAt(i) - 'a';
            curr = curr.next[c];

            for (int patternIdx : curr.matchedPatternIndices) {
                matches.get(patternIdx).add(i);
            }
        }

        return matches;
    }
}
```

---

# Part 2: Suffix Automaton (SAM)

## 1. First-Principles Intuition

A **Suffix Automaton (SAM)** is a Directed Acyclic Word Graph (DAWG) that encodes **all $O(N^2)$ substrings** of a string $S$ of length $N$ in:
- **At most $2N - 1$ states** (vertices).
- **At most $3N - 4$ transitions** (edges).
- **$O(N)$ time and space** to construct online.

### End-Position Equivalence Classes ($endpos$)
Let $S$ be a string. For any substring $u$, define:
$$endpos(u) = \{ \text{ending indices of occurrences of } u \text{ in } S \}$$

> **Key Invariant 1**: Two substrings $u$ and $v$ belong to the **same SAM state** if and only if $endpos(u) = endpos(v)$.

```
Example: S = "ababa"
Substrings:
"a":     endpos = {0, 2, 4}  -> State A
"aba":   endpos = {2, 4}     -> State B
"ba":    endpos = {2, 4}     -> State B (Same state as "aba"!)
"ababa": endpos = {4}        -> State C
"baba":  endpos = {4}        -> State C
```

> **Key Invariant 2**: For any state $u$, all substrings in state $u$ have lengths forming a contiguous range $[\text{minlen}(u), \text{maxlen}(u)]$. Furthermore:
> $$\text{minlen}(u) = \text{len}(\text{link}[u]) + 1$$

---

## 2. Suffix Links (`link`) & The Link Tree

- **Suffix Link (`link[u]`)**: Points to the state whose $endpos$ set is the **smallest strict superset** of $endpos(u)$.
- The suffix links form a directed tree rooted at state `0` (the **Suffix Link Tree**), which is mathematically isomorphic to the **Suffix Tree of the reversed string $S^R$**.

```
                   State 0: Root (len=0, endpos={0,1,2,3,4})
                            /                 \
        State A ("a"): len=1, endpos={0,2,4}  State D ("b"): len=1, endpos={1,3}
                   |                                  |
    State B ("ba", "aba"): len=2..3, endpos={2,4}    State E ("bab", "ab"): len=2..3, endpos={3}
                   |
 State C ("baba", "ababa"): len=4..5, endpos={4}
```

---

## 3. Online Linear Construction Algorithm

To extend the automaton with character $c$:
1. Create state `cur` with $\text{len}[\text{cur}] = \text{len}[\text{last}] + 1$.
2. Walk backward via suffix links: $p = \text{last}$. While $p \neq -1$ and $\text{next}[p][c] == -1$, set $\text{next}[p][c] = \text{cur}$, $p = \text{link}[p]$.
3. If $p == -1$: set $\text{link}[\text{cur}] = 0$.
4. Else, let $q = \text{next}[p][c]$:
   - **Case A**: $\text{len}[q] == \text{len}[p] + 1$. Set $\text{link}[\text{cur}] = q$.
   - **Case B**: $\text{len}[q] > \text{len}[p] + 1$. **Clone state $q$ into `clone`**:
     - $\text{len}[\text{clone}] = \text{len}[p] + 1$.
     - Copy transitions $\text{next}[\text{clone}] = \text{next}[q]$.
     - Set $\text{link}[\text{clone}] = \text{link}[q]$.
     - Redirect: $\text{link}[q] = \text{clone}$, $\text{link}[\text{cur}] = \text{clone}$.
     - Redirect transitions from ancestors: while $p \neq -1$ and $\text{next}[p][c] == q$, set $\text{next}[p][c] = \text{clone}$, $p = \text{link}[p]$.
5. Set $\text{last} = \text{cur}$.

---

## 4. Complete Production-Grade Suffix Automaton Java Implementation

```java
package patterns.strings;

import java.util.Arrays;

public class SuffixAutomaton {

    public static class State {
        public int len;
        public int link;
        public int[] next = new int[26];

        public State() {
            Arrays.fill(next, -1);
        }
    }

    private final State[] st;
    private int size;
    private int last;

    public SuffixAutomaton(int maxLen) {
        // Max states is 2 * maxLen
        this.st = new State[2 * maxLen];
        for (int i = 0; i < 2 * maxLen; i++) {
            st[i] = new State();
        }
        st[0].len = 0;
        st[0].link = -1;
        this.size = 1;
        this.last = 0;
    }

    public void extend(char ch) {
        int c = ch - 'a';
        int cur = size++;
        st[cur].len = st[last].len + 1;

        int p = last;
        while (p != -1 && st[p].next[c] == -1) {
            st[p].next[c] = cur;
            p = st[p].link;
        }

        if (p == -1) {
            st[cur].link = 0;
        } else {
            int q = st[p].next[c];
            if (st[p].len + 1 == st[q].len) {
                st[cur].link = q;
            } else {
                // Clone state q
                int clone = size++;
                st[clone].len = st[p].len + 1;
                System.arraycopy(st[q].next, 0, st[clone].next, 0, 26);
                st[clone].link = st[q].link;

                while (p != -1 && st[p].next[c] == q) {
                    st[p].next[c] = clone;
                    p = st[p].link;
                }

                st[q].link = clone;
                st[cur].link = clone;
            }
        }

        last = cur;
    }

    public void build(String s) {
        for (char ch : s.toCharArray()) {
            extend(ch);
        }
    }

    /**
     * Counts the total number of distinct substrings in O(N).
     * Formula: Sum_{v > 0} (len[v] - len[link[v]])
     */
    public long countDistinctSubstrings() {
        long total = 0;
        for (int i = 1; i < size; i++) {
            total += st[i].len - st[st[i].link].len;
        }
        return total;
    }

    /**
     * Checks whether query string P is a substring of S in O(|P|).
     */
    public boolean containsSubstring(String pattern) {
        int curr = 0;
        for (char ch : pattern.toCharArray()) {
            int c = ch - 'a';
            if (st[curr].next[c] == -1) return false;
            curr = st[curr].next[c];
        }
        return true;
    }

    /**
     * Computes the Longest Common Substring between S and another string T in O(|T|).
     */
    public String longestCommonSubstring(String t) {
        int curr = 0;
        int currLen = 0;
        int maxLen = 0;
        int bestEnd = 0;

        for (int i = 0; i < t.length(); i++) {
            int c = t.charAt(i) - 'a';

            while (curr != 0 && st[curr].next[c] == -1) {
                curr = st[curr].link;
                currLen = st[curr].len;
            }

            if (st[curr].next[c] != -1) {
                curr = st[curr].next[c];
                currLen++;
            }

            if (currLen > maxLen) {
                maxLen = currLen;
                bestEnd = i;
            }
        }

        return maxLen == 0 ? "" : t.substring(bestEnd - maxLen + 1, bestEnd + 1);
    }
}
```

---

## 5. Summary of SAM Superpowers

1. **Distinct Substrings**: $O(N)$ calculation via `sum(len[v] - len[link[v]])`.
2. **Substring Search**: $O(|P|)$ per query.
3. **Longest Common Substring (LCS)**: $O(|S| + |T|)$ without suffix array LCP tables.
4. **Lexicographically $k$-th Substring**: Path traversal on DAG in $O(|S|)$.
5. **Occurrences Count**: Push counts up the suffix link tree in $O(N)$ with reverse topological sort.
