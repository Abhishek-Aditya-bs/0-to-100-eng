# 11. Counting Patterns

> **CSES 2103** · [Task page](https://cses.fi/problemset/task/2103)
> **Difficulty** ★★★★★ · **Pattern** Suffix automaton, endpos sizes up
> the link tree
> **LeetCode cousin** none — pure CP. LC 1698 (Number of Distinct
> Substrings) uses the same structure with a different aggregate
> **Harness** FastIO required

---

## 1. The problem

One fixed string `s`, then `k` patterns. For each pattern print **how
many positions of `s` it starts at** — the number of occurrences, with
overlaps counted.

**Input.** Line 1: the string `s`. Line 2: integer `k`. Then `k` lines,
one pattern each. Everything is lowercase `a…z`.

**Output.** `k` lines, one count each.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` (length of `s`) | `1 ≤ n ≤ 10⁵` |
| `k` | `1 ≤ k ≤ 5·10⁵` |
| Σ pattern lengths | `≤ 5·10⁵` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
aybabtu
3
bab
abc
a

Output
1
0
2
```

`bab` occurs once (positions 3–5), `abc` never, and `a` twice — at
positions 1 and 4. Note that a missing pattern must print `0`, not be
skipped.

---

## 2. What is really being asked

**This is file 10 with the answer upgraded from a bit to a number.**
Same automaton, same walk, same `O(|p|)` query. The only new question is
what to store *in* each state so the walk ends on a count.

**The right object is `endpos`.** For a substring `t`, `endpos(t)` is the
set of positions in `s` where an occurrence of `t` ends. Its size is the
occurrence count. The suffix automaton's states are exactly the
equivalence classes of substrings that share an `endpos` set — so every
string in a state has the *same* count, and one integer per state
answers every query in that class at once.

**And `endpos` sets nest along the suffix links.** If `u` is a proper
suffix of `t`, then `endpos(t) ⊆ endpos(u)`: wherever the longer one
ends, the shorter one ends too. The suffix-link tree *is* that
containment order, which means `|endpos(v)|` is a **subtree sum** over
the link tree.

**So the algorithm is: seed, then sum up a tree.** Seed `1` on each state
that a real prefix of `s` lands on, `0` on clones, then push every value
to its link-parent in order of decreasing `len`. That is one counting
sort and one linear pass.

---

## 3. Brute force

"For each pattern, slide it over `s` and count matches."

**Cost.** Time `O(n · Σ|p|)`, space `O(1)`.

```
Σ|p| = 5·10⁵, n = 10⁵
⇒ 5·10⁵ × 10⁵ = 5·10¹⁰ character comparisons
Java does ~10⁸ simple ops/s ⇒ ~500 s ⇒ TLE (limit 1.00 s)
```

**The upgrade that still dies.** KMP counts occurrences of one pattern in
`O(n + |p|)`, which is optimal *for one pattern*. With `k = 5·10⁵`
patterns the `n` term is paid 5·10⁵ times:

```
k · n = 5·10⁵ × 10⁵ = 5·10¹⁰   ⇒ identical TLE
```

**Read it as:** exactly as in file 10, `n` has to disappear from the
per-query cost. Preprocessing `s` is not an optimisation, it is the only
shape that fits.

---

## 4. Optimal approach

### 4.1 Seeding the counts

Build the suffix automaton of `s` (file 10, §4.3 — the `extend` routine
and the clone rule are unchanged). During construction:

```
 cnt[cur]   = 1     cur is created when prefix s[1..i] is appended,
                    so position i is an endpos of that prefix
 cnt[clone] = 0     a clone owns no prefix of its own; it only
                    inherits occurrences from its children
```

**Read it as:** the seed marks the `n` positions where the prefixes end,
one per character of `s`. Everything else is inherited.

- `cur` — the state created for the whole prefix read so far
- `clone` — a state produced by splitting an over-greedy state; it
  represents shorter strings that were already reachable, never a new
  prefix endpoint

### 4.2 Summing up the suffix-link tree

```
 s = a b b            suffix-link tree, cnt = |endpos|

                  (0) ε
                 ╱      ╲
         cnt 1 (1)        (4) cnt 0 → 2      ← CLONE
               "a"        "b"
                         ╱    ╲
               cnt 1  (2)      (3) cnt 1
                      "ab"     "bb","abb"

  seeds:  1 on states 1, 2, 3   (prefixes a, ab, abb)
          0 on state 4          (the clone)
  push by decreasing len: 3 gives 1 to 4, 2 gives 1 to 4
                          ⇒ cnt[4] = 2, and "b" does occur twice
```

**Invariant.** After processing every state of length `> L`, each state
of length `> L` holds the true `|endpos|` of all its strings.

**Why sorting by `len` is a valid topological order.** `link[v]` always
satisfies `len[link[v]] < len[v]` strictly. So walking states from
largest `len` to smallest guarantees every child is finished before its
parent is read, and states that *tie* on `len` can never be each other's
parent — the order among ties is free.

That order comes from a counting sort on `len` (values in `0…n`), not a
DFS: the link tree can be a path of 2·10⁵ nodes and a recursive DFS would
blow the JVM stack (trap 5 in 00-Java-Toolkit.md).

### 4.3 Answering a query

Walk the pattern from state `0`, one edge per character:

```
 fell off an edge  →  the pattern is not a substring  →  print 0
 survived to the end at state v  →  print cnt[v]
```

**Read it as:** the state you land on owns your pattern, and every string
that state owns has the same occurrence count, so the answer is a single
array read. Cost `O(|p|)`, independent of `n`.

Sanity check against the sample: `a` lands on the state whose `endpos`
is `{1, 4}` in `aybabtu`, giving `2`; `abc` dies on the missing `c`-edge,
giving `0`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] len, link, nxt, cnt;   // nxt flat: nxt[v * 26 + c]
    static int sz, last;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        char[] s = io.next().toCharArray();
        int n = s.length;

        int cap = 2 * n + 5;            // SAM has ≤ 2n−1 states
        len = new int[cap];
        link = new int[cap];
        cnt = new int[cap];
        nxt = new int[cap * 26];
        Arrays.fill(nxt, -1);           // 0 is the root, so -1 = none
        link[0] = -1;
        sz = 1;
        last = 0;
        for (char ch : s) extend(ch - 'a');

        // counting sort states by len, then push cnt up the links
        int[] bucket = new int[n + 2];
        for (int v = 0; v < sz; v++) bucket[len[v]]++;
        for (int i = 1; i <= n; i++) bucket[i] += bucket[i - 1];
        int[] order = new int[sz];
        for (int v = sz - 1; v >= 0; v--) order[--bucket[len[v]]] = v;
        for (int i = sz - 1; i >= 1; i--) {   // longest first
            int v = order[i];
            cnt[link[v]] += cnt[v];
        }

        int k = io.nextInt();
        while (k-- > 0) {
            int c = io.read();              // stream the pattern:
            while (c <= ' ') c = io.read(); // no String per query
            int v = 0;
            while (c > ' ') {
                if (v >= 0) v = nxt[v * 26 + (c - 'a')];
                c = io.read();              // drain even when dead
            }
            io.println(v >= 0 ? cnt[v] : 0);
        }
        io.flush();
    }

    static void extend(int c) {
        int cur = sz++;
        len[cur] = len[last] + 1;
        link[cur] = -1;
        cnt[cur] = 1;                  // a real prefix ends here
        int p = last;
        while (p != -1 && nxt[p * 26 + c] == -1) {
            nxt[p * 26 + c] = cur;
            p = link[p];
        }
        if (p == -1) {
            link[cur] = 0;
        } else {
            int q = nxt[p * 26 + c];
            if (len[p] + 1 == len[q]) {
                link[cur] = q;
            } else {
                int cl = sz++;         // split the over-greedy q
                len[cl] = len[p] + 1;
                link[cl] = link[q];
                cnt[cl] = 0;           // clones own no prefix
                System.arraycopy(nxt, q * 26, nxt, cl * 26, 26);
                while (p != -1 && nxt[p * 26 + c] == q) {
                    nxt[p * 26 + c] = cl;
                    p = link[p];
                }
                link[q] = cl;
                link[cur] = cl;
            }
        }
        last = cur;
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();
        FastIO() { in = new DataInputStream(System.in); }
        int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length); ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }
        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }
        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }
        void println(int x) { sb.append(x).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n=10⁵, Σ\|p\|=5·10⁵ |
|---|---|---|---|
| Slide each pattern | `O(n·Σ\|p\|)` | `O(1)` | `5·10¹⁰`, TLE |
| KMP per pattern | `O(k·n + Σ\|p\|)` | `O(\|p\|)` | `5·10¹⁰`, TLE |
| SAM + endpos sums | `O(26n + Σ\|p\|)` | `O(26n)` | ~0.12 s, AC |

Build, counting sort and link pass are all linear in the number of
states. The `(2n+5) × 26` transition table is ~21 MB and dominates
memory; `cnt`, `order` and `bucket` add under 2 MB.

---

## 7. Gotchas

- **`cnt[clone] = 0`, never `1`.** A clone is a split of an existing
  class, not a new prefix endpoint. Seeding it with `1` inflates the
  clone and every ancestor above it — the sample still passes, the large
  tests do not.
- **Counting sort, not a recursive DFS, for the link tree.** Its depth
  reaches `n`; recursion overflows the JVM stack at 10⁵ (trap 5).
- **Ties on `len` are safe.** `len[link[v]] < len[v]` strictly, so two
  states of equal `len` can never be parent and child and their relative
  order does not matter.
- **`println(int)`, not `println(Object)`.** `k` is 5·10⁵; an `Object`
  overload boxes every answer into an `Integer` (trap 7).
- **A dead walk must still drain its token.** Stop reading bytes the
  moment `v` becomes `-1` and the next query starts mid-pattern.
- **`int` is enough for `cnt`.** Every count is `≤ n = 10⁵`. Only if a
  follow-up asked for the *sum* of all occurrence counts would `long`
  become mandatory (that sum can reach ~`5·10¹⁰`).

---

## 8. Interview angle

- **What gets probed.** "Count occurrences, not just existence." The
  interviewer is checking whether you know that each automaton state
  carries a whole class of substrings with one shared occurrence count,
  rather than reaching for a per-pattern scan. The phrase they want is
  *endpos set*.
- **The mirror-image answer.** Aho-Corasick over the patterns also works:
  scan `s` once bumping a counter at each visited node, then push the
  counters *up the failure-link tree*. Same subtree-sum idea, mirrored —
  and worth saying out loud, because it shows you see the failure-link
  tree and the suffix-link tree as the same kind of object.
- **The follow-up they ask next.** "Give me the positions, not the
  count." Now the answer is the `endpos` *set*, which is not linear in
  total size. You merge children's sets small-to-large up the link tree
  in `O(n log n)`, or make the tree persistent — that jump from a sum to
  a set is where the problem stops being linear.
- **Transfers to.** LC 1698 (distinct substrings, the same states with
  `Σ (len[v] − len[link[v]])` instead of counts) and LC 1044 (Longest
  Duplicate Substring — the longest `v` with `cnt[v] ≥ 2`, which this
  exact array gives you).
