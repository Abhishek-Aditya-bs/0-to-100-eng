# 10. Finding Patterns

> **CSES 2102** · [Task page](https://cses.fi/problemset/task/2102)
> **Difficulty** ★★★★★ · **Pattern** Suffix automaton, substring
> membership
> **LeetCode cousin** none — pure CP. LC 1698 (Number of Distinct
> Substrings) is the nearest use of the same structure
> **Harness** FastIO required

---

## 1. The problem

One fixed string `s`, then `k` patterns. For each pattern say whether it
occurs somewhere inside `s` as a contiguous substring.

**Input.** Line 1: the string `s`. Line 2: integer `k`. Then `k` lines,
one pattern each.

**Output.** `k` lines, `YES` or `NO`.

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
ayba

Output
YES
NO
YES
```

`bab` sits at positions 3–5 and `ayba` at 1–4. `abc` never appears —
`ab` does, but no `c` follows it.

---

## 2. What is really being asked

**The asymmetry in the constraints is the whole problem.** One text of
10⁵ characters, but up to 5·10⁵ patterns. Any algorithm that touches `s`
once per pattern pays `k · n = 5·10¹⁰`. The only survivable shape is
*preprocess `s` once, then answer each pattern in `O(|p|)`* — total
`O(n + Σ|p|)`.

**Name the object: the set of substrings of `s` is a regular language.**
So it has a minimal deterministic automaton, and that automaton is the
**suffix automaton** (SAM) of `s`. Its states are the equivalence classes
of substrings that share an `endpos` set — the set of positions where
they end. Feeding a pattern into it and not falling off an edge *is* the
membership test.

**The size bound is the reason this is practical.** A suffix automaton
over `n` characters has at most `2n − 1` states and `3n − 4` transitions
— linear, not quadratic, even though it recognises all `O(n²)`
substrings. A suffix *trie* would be quadratic and die here.

**The mirror-image solution also exists.** Aho-Corasick preprocesses the
*patterns* into one trie with failure links and scans `s` once. Same
complexity, equally correct. The suffix automaton is chosen here because
file 11 asks for occurrence *counts* of the same patterns, and the SAM
gives those for free while Aho-Corasick needs extra bookkeeping.

---

## 3. Brute force

The honest first answer: "call `s.indexOf(p)` for each pattern."

**Cost.** Time `O(n · Σ|p|)` worst case, space `O(1)`.

```
Σ|p| = 5·10⁵, n = 10⁵
⇒ 5·10⁵ × 10⁵ = 5·10¹⁰ character comparisons
Java does ~10⁸ simple ops/s ⇒ ~500 s ⇒ TLE (limit 1.00 s)
```

**The upgrade that still dies.** "Use KMP per pattern" — `O(n + |p|)`
each, which sounds linear. But it is linear *per pattern*, and there are
5·10⁵ of them:

```
k · n = 5·10⁵ × 10⁵ = 5·10¹⁰   ⇒ identical TLE
```

**Read it as:** the `n` term must leave the per-pattern cost entirely.
That forces preprocessing of `s`, which is the whole insight.

---

## 4. Optimal approach

### 4.1 The automaton, drawn

Take `s = abb`. Its suffix automaton has 5 states:

```
 s = a b b       a DFA that accepts exactly the substrings of s

          ┌──a──▶ (1) ──b──▶ (2) ──b──┐
    (0) ──┤        len 1      len 2   ├──▶ (3) len 3
          └──b──▶ (4) ───────b────────┘
                  len 1, a CLONE

  a   → 1        ab  → 2       abb → 3
  b   → 4        bb  → 3       ba  → dead: state 4 has no 'a'
```

Every walk that survives spells a substring; every dead end spells a
non-substring. Five distinct substrings (`a b ab bb abb`), five accepted
walks.

### 4.2 The suffix-link tree

Each state `v` owns the strings of lengths `(len[link[v]], len[v]]` that
share one `endpos` set. `link[v]` points at the state owning the next
shorter suffix. Those links form a tree:

```
                (0)  ε
               ╱     ╲
        "a"  (1)     (4)  "b"          ← 4 is the clone
                    ╱   ╲
           "ab"  (2)     (3)  "bb", "abb"
```

**Read it as:** walking up the suffix links from any state enumerates
all suffixes of its strings, shortening one class at a time.

- `len[v]` — the longest string in state `v`
- `link[v]` — the state holding that string's longest proper suffix
  that falls in a *different* class
- state `v` owns exactly `len[v] − len[link[v]]` distinct strings, so
  `Σ (len[v] − len[link[v]])` = the number of distinct substrings — `1 +
  1 + 1 + 2 = 5` here, which is the LC 1698 answer for free

### 4.3 Building it — and what a clone is

Append characters one at a time. `last` is the state of the whole prefix
so far. Appending `c` makes a new state `cur` with `len[cur] =
len[last]+1`, then walks up the suffix links from `last` adding `c`-edges
to `cur` — every suffix that had no `c`-edge now has one.

The walk stops at the first state `p` that already has a `c`-edge, to
some state `q`. Two cases:

```
 len[p] + 1 == len[q]   →  link[cur] = q.   Clean: q's strings are
                           exactly the suffixes we needed.

 len[p] + 1 <  len[q]   →  q is too greedy. Split it: CLONE q into
                           a state of length len[p]+1, copy q's
                           whole transition row, redirect the
                           c-edges that pointed at q, and hang both
                           q and cur under the clone.
```

**Read it as:** a clone appears when an existing state mixes strings that
have just stopped sharing an `endpos` set. Cloning splits that class in
two and is the only reason the state count can exceed `n + 1`.

**Trace on `abb`, the step where the clone happens:**

```
 after "ab":  states 0,1,2;  0-a→1, 0-b→2, 1-b→2;  last = 2
 append 'b':  cur = 3, len = 3, p = 2
              nxt[2]['b'] empty → set 2-b→3, p = link[2] = 0
              nxt[0]['b'] = 2  → stop.  q = 2
              len[0]+1 = 1  ≠  len[2] = 2   ⇒  CLONE
              cl = 4, len[4] = 1, link[4] = 0, copy row of 2
              redirect 0-b→4;  link[2] = 4, link[3] = 4
```

**Invariant.** After every `extend`, the automaton accepts exactly the
substrings of the prefix read so far, and `len`/`link` describe the
`endpos` classes of that prefix.

### 4.4 Answering a query

Start at state `0`, follow one edge per pattern character. Fall off the
edge set at any point and the answer is `NO`; survive to the end and it
is `YES`. Cost `O(|p|)` with no dependence on `n`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] len, link, nxt;    // nxt is flat: nxt[v * 26 + c]
    static int sz, last;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        char[] s = io.next().toCharArray();
        int n = s.length;

        int cap = 2 * n + 5;        // SAM has ≤ 2n−1 states
        len = new int[cap];
        link = new int[cap];
        nxt = new int[cap * 26];
        Arrays.fill(nxt, -1);       // 0 is the root, so -1 = no edge
        link[0] = -1;
        sz = 1;
        last = 0;
        for (char ch : s) extend(ch - 'a');

        int k = io.nextInt();
        while (k-- > 0) {
            int c = io.read();              // stream the pattern:
            while (c <= ' ') c = io.read(); // no String per query
            int v = 0;
            while (c > ' ') {
                if (v >= 0) v = nxt[v * 26 + (c - 'a')];
                c = io.read();              // keep draining on -1
            }
            io.println(v >= 0 ? "YES" : "NO");
        }
        io.flush();
    }

    static void extend(int c) {
        int cur = sz++;
        len[cur] = len[last] + 1;
        link[cur] = -1;
        int p = last;
        while (p != -1 && nxt[p * 26 + c] == -1) {
            nxt[p * 26 + c] = cur;          // suffixes lacking c
            p = link[p];
        }
        if (p == -1) {
            link[cur] = 0;
        } else {
            int q = nxt[p * 26 + c];
            if (len[p] + 1 == len[q]) {
                link[cur] = q;              // clean attach
            } else {
                int cl = sz++;              // split q
                len[cl] = len[p] + 1;
                link[cl] = link[q];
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
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n=10⁵, Σ\|p\|=5·10⁵ |
|---|---|---|---|
| `indexOf` per pattern | `O(n·Σ\|p\|)` | `O(1)` | `5·10¹⁰`, TLE |
| KMP per pattern | `O(k·n + Σ\|p\|)` | `O(\|p\|)` | `5·10¹⁰`, TLE |
| Suffix automaton | `O(26n + Σ\|p\|)` | `O(26n)` | ~0.15 s, AC |

The transition table dominates memory: `(2n+5) × 26` ints ≈ 21 MB at
`n = 10⁵`. Comfortable at 512 MB, but it is why the flat `int[]` matters
— a `HashMap` per state would be roughly ten times that and far slower.

---

## 7. Gotchas

- **Size the arrays at `2n + 5`.** The bound is `2n − 1` states, reached
  by strings like `abbb…b`. Sizing at `n + 1` passes the small tests and
  throws on the big ones.
- **`-1` is "no edge", not `0`.** State `0` is the root, so a zero-filled
  table would claim every state has every edge back to the root and
  answer `YES` to everything.
- **The clone must copy the whole transition row.** `System.arraycopy`
  of all 26 slots — sharing or partially copying silently loses
  substrings that only the clone can reach.
- **Do not build a `String` per pattern.** `k` is 5·10⁵; stream the
  bytes and walk the automaton as you read. Once the walk dies you must
  still consume the rest of the token or the next query reads garbage.
- **`nextInt` stops at `c < '0'` — letters are `≥ '0'`.** Reading `k`
  works only because a newline separates it from the first pattern.
- **Flat `int[]`, never `HashMap<Character,Integer>`** (trap 6 in
  00-Java-Toolkit.md). At 2·10⁵ states the boxing alone loses the limit.

---

## 8. Interview angle

- **What gets probed.** "Many queries against one fixed text." The
  expected move is to invert the preprocessing: build a structure over
  the text, not over each query. Saying that sentence before naming any
  algorithm is what they are listening for.
- **The fork they will ask about.** Aho-Corasick is the mirror image —
  preprocess the *patterns*, scan the text once, `O(Σ|p|·26 + n)`. Both
  pass. The tiebreak is what comes next: counts and distinct-substring
  questions favour the SAM, streaming-text and "which pattern matched
  where" favour Aho-Corasick.
- **The follow-up they ask next.** "How many *distinct* substrings does
  `s` have?" — `Σ (len[v] − len[link[v]])` over all states, one loop,
  which is LC 1698 exactly. Then "longest common substring of `s` and
  `t`": run `t` through `s`'s automaton carrying a current match length,
  dropping to `len[link[v]]` whenever you fall off.
- **Transfers to.** LC 1698 and LC 1044 (Longest Duplicate Substring —
  the SAM solves it deterministically where hashing is Monte-Carlo), and
  the next file in this folder, which counts occurrences on this exact
  structure.
