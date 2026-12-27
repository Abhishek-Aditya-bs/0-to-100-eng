# 12. Pattern Positions

> **CSES 2104** · [Task page](https://cses.fi/problemset/task/2104)
> **Difficulty** ★★★★★ · **Pattern** Suffix automaton, first endpos
> **LeetCode cousin** Stream of Characters (LC 1032) — same
> "index once, answer many" instinct, built over the other side
> **Harness** FastIO required

---

## 1. The problem

You get one text `s` and then `k` patterns. For every pattern print the
**1-indexed start of its first occurrence** in `s`, or `-1` if it never
occurs. The patterns are unrelated and there are up to half a million.

**Input.** Line 1: string `s` of length `n`. Line 2: `k`. Then `k`
lines, one pattern each, all lowercase `a`–`z`.
**Output.** `k` lines, one integer each.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `k` | `1 ≤ k ≤ 5·10⁵` |
| Σ pattern lengths | `≤ 5·10⁵` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
aybabtu
3
bab
abc
a

Output
3
-1
1
```

`aybabtu` holds `bab` at positions 3–5, never contains `abc`, and its
first `a` sits at position 1.

---

## 2. What is really being asked

**One text, many queries — so the text gets indexed, not the
patterns.** Every pattern is a substring query against a fixed `s`.
Once the query count dwarfs the text length, you pay once to build a
structure over `s` and answer each pattern in time `O(|p|)`.

**Name it: suffix automaton with a `firstpos` annotation.** A yes/no
oracle is not enough — you need the earliest *end* position of each
substring, which is the minimum of its endpos set. The SAM of `s` is a
DAG of fewer than `2n` states whose root-paths spell exactly the
substrings of `s`, each state grouping the substrings that share one
endpos set. Store that minimum: a query is a walk plus a subtraction.

---

## 3. Brute force

**The honest first idea:** "for each pattern, run KMP over `s`" — the
textbook answer for *one* pattern, and still far too slow here because
the text is rescanned once per pattern.

**Cost.** Time `O(k·n + Σ|p|)`, space `O(n)`.

```
k · n = 5·10⁵ × 10⁵ = 5 × 10¹⁰ character comparisons
Java does ~10⁸ simple ops/s  ⇒  ~500 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** each pattern is cheap alone, but scanning the text half
a million times is not. Anything that touches `s` once per pattern is
dead; the scan of `s` must happen **once, before any query arrives**.

---

## 4. Optimal approach

A **suffix automaton** is the minimal DFA accepting every suffix of
`s`: a substring is present ⇔ its walk from the root does not fall off,
and each state owns a contiguous range of lengths plus one shared
`endpos` set. Take `s = abab` — arrows are transitions, the tree below
is the same states joined by **suffix links** (`link[v]` = state of the
longest proper suffix that lives in another state).

```
transitions (the DAG that spells every substring)

          a          b          a          b
     0 ──────► 1 ──────► 2 ──────► 3 ──────► 4
     │                   ▲
     └──────── b ────────┘

suffix-link tree (parent = drop the first character)

     0  root, empty string
     ├── 1  "a"              endpos {1,3}   firstpos 1
     │   └── 3  "ba","aba"   endpos {3}     firstpos 3
     └── 2  "b","ab"         endpos {2,4}   firstpos 2
         └── 4  "bab","abab" endpos {4}     firstpos 4
```

A child's endpos is always a **subset** of its parent's — `{4} ⊂ {2,4}`
— which is precisely why the links form a tree.

**The steps.**

1. Build the SAM online. When state `cur` is created for the prefix
   `s[1..i]` its endpos is `{i}`, so `firstpos[cur] = i`.
2. When a state `q` is **split**, the clone inherits `firstpos[q]` —
   the clone's extra occurrences all sit at the current position, the
   largest one, so the minimum cannot move.
3. Walk a pattern from the root; fall off ⇒ `-1`. Landing on `v`, the
   earliest occurrence *ends* at `firstpos[v]`:

```
start = firstpos(v) − |p| + 1        (1-indexed)
```

**Read it as:** the first place the substring finishes, minus its own
length, plus one, is the first place it begins.

- `firstpos(v)` — smallest element of that state's endpos set
- `|p|` — the pattern's length

**Invariant.** After `i` characters, the automaton accepts exactly the
substrings of `s[1..i]` and every `firstpos` is the minimum end
position of the strings its state represents.

Trace `bab`: root ─b→ 2 ─a→ 3 ─b→ 4, `firstpos = 4`, length 3, so
`4 − 3 + 1 = 2`, and `abab` does hold `bab` at index 2.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] nxt;              // flat 26-way table: v*26 + c
    static int[] link, len, first; // suffix link, length, min endpos
    static int sz, last;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = new byte[500005];
        int n = io.nextToken(s);

        int cap = 2 * n + 5;
        nxt = new int[cap * 26];
        Arrays.fill(nxt, -1);
        link = new int[cap];
        len = new int[cap];
        first = new int[cap];
        sz = 1; last = 0; link[0] = -1;   // state 0 is the root
        for (int i = 0; i < n; i++) extend(s[i] - 'a', i);

        int k = io.nextInt();
        byte[] p = new byte[500005];
        for (int q = 0; q < k; q++) {
            int m = io.nextToken(p);
            int v = 0;
            for (int i = 0; i < m && v >= 0; i++)
                v = nxt[v * 26 + (p[i] - 'a')];
            // first[v] is a 0-indexed END position
            io.println(v < 0 ? -1 : first[v] - m + 2);
        }
        io.flush();
    }

    static void extend(int c, int pos) {
        int cur = sz++;
        len[cur] = len[last] + 1;
        first[cur] = pos;
        int v = last;
        while (v != -1 && nxt[v * 26 + c] == -1) {
            nxt[v * 26 + c] = cur;
            v = link[v];
        }
        if (v == -1) {
            link[cur] = 0;
        } else {
            int q = nxt[v * 26 + c];
            if (len[v] + 1 == len[q]) {
                link[cur] = q;
            } else {
                int cl = sz++;                 // split q
                len[cl] = len[v] + 1;
                link[cl] = link[q];
                first[cl] = first[q];    // clone keeps min endpos
                System.arraycopy(nxt, q * 26, nxt, cl * 26, 26);
                while (v != -1 && nxt[v * 26 + c] == q) {
                    nxt[v * 26 + c] = cl;
                    v = link[v];
                }
                link[q] = cl;
                link[cur] = cl;
            }
        }
        last = cur;
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();
        FastIO() { in = new DataInputStream(System.in); }
        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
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
        // reads one token into dst, returns its length
        int nextToken(byte[] dst) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int m = 0;
            while (c > ' ') { dst[m++] = (byte) c; c = read(); }
            return m;
        }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| `indexOf` per pattern | `O(n · Σ\|p\|)` | `O(1)` | `5·10¹⁰` — TLE |
| KMP per pattern | `O(k·n + Σ\|p\|)` | `O(n)` | `5·10¹⁰` — TLE |
| Aho–Corasick on patterns | `O(26·Σ\|p\| + n)` | `O(26·Σ\|p\|)` | AC |
| **Suffix automaton** | `O(26n + Σ\|p\|)` | `O(26n)` | `~3·10⁶` — AC |

The SAM has `< 2n` states; the `26n` is the flat table, not the work.

---

## 7. Gotchas

- **The clone's `firstpos` is inherited, never reset.**
  `first[cl] = first[q]` is the one line that decides correctness;
  `first[cl] = pos` passes small tests and fails whenever a query
  routes through a split state.
- **End position, not start position.** Dropping `− |p| + 1` makes
  every answer too large by `|p| − 1`; the code stores 0-indexed ends,
  hence `first[v] - m + 2`.
- **`k` is `5·10⁵`:** no `println` in the loop, no `String` per
  pattern — reuse one `byte[]` (traps 2 and 6 in the toolkit). And
  never a `HashMap<Character,Integer>` per state: `2·10⁵` boxed maps
  blow both limits, while a flat `int[26 * states]` is 21 MB and
  cache-warm.
- A pattern longer than `n` just falls off — no special case — and
  absent patterns print `-1`, not `0`.

---

## 8. Interview angle

- **The probe is "which side do you index?"** Many patterns, one
  fixed text ⇒ index the text (suffix automaton, suffix array); one
  streamed text, a fixed dictionary ⇒ index the patterns
  (Aho–Corasick). Saying that out loud is most of the answer.
- **The follow-up is "now count occurrences"** — CSES 2103, solved by
  propagating `cnt` up the suffix-link tree in decreasing `len` order;
  "last occurrence" is the same pass with `max` instead of `min`.
- **Expect "why is the state count linear?"** Endpos sets are laminar
  — any two are nested or disjoint — so they are the nodes of a tree
  over `n` leaves with no unary internal node, giving `< 2n` states.
  The same reflex carries LC 1032 and LC 1044.
