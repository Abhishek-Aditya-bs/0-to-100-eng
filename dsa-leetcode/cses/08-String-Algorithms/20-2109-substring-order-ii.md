# 20. Substring Order II

> **CSES 2109** · [Task page](https://cses.fi/problemset/task/2109)
> **Difficulty** ★★★★★ · **Pattern** Suffix automaton + occurrence DP
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required

## 1. The problem

Same question as the previous file, one word changed: sort **all**
substrings — duplicates included — and print the `k`-th.

**Input.** Line 1: a string of length `n` over `a…z`. Line 2: `k`.
**Output.** The `k`-th smallest substring, counted with multiplicity.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `k` | `1 ≤ k ≤ n(n+1)/2` ≈ `5·10⁹` |
| multiset size | exactly `n(n+1)/2` |
| time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
baabaa
10

Output
ab
```

The ten smallest are `a, a, a, a, aa, aa, aab, aaba, aabaa, ab`:
`a` occupies four slots because it occurs four times.

## 2. What is really being asked

**The one-word change breaks the suffix-array walk.** In Substring
Order I each suffix owned a clean block of fresh substrings and the
block size was `n - sa[i] - lcp[i]`. With multiplicity that block
structure dies: the string `a` is not one item, it is `occ(a)` items,
and its occurrences are scattered across many suffixes that are not
adjacent in the array.

**So the question becomes: how many times does each distinct
substring occur?** Sort the distinct substrings, give each one a
block of width `occ(t)`, and find which block holds `k`. That is the
whole problem — you need a structure that carries *occurrence counts*
next to *lexicographic descent*.

**The suffix automaton is exactly that structure.** It is the minimal
DFA accepting every substring of `s`. It has at most `2n - 1` states
and `3n - 4` transitions, so it is linear. Every path from the start
state spells a distinct substring, and the state you land in knows
how many times that substring occurs. Walking its edges in
alphabetical order *is* a lexicographic enumeration.

## 3. Brute force

The honest first idea: generate all `n(n+1)/2` substrings, sort them,
take index `k-1`. One notch cleverer — reusing the LCP block walk from
Substring Order I — is worse, because it is *wrong*: it counts each
distinct string once.

**Cost.** Time `O(n² log n)` comparisons on `O(n)`-length strings,
space `O(n³)` bytes.

```
n = 10⁵  ⇒  items = n(n+1)/2 ≈ 5·10⁹ String objects
object headers alone ≈ 5·10⁹ × 40 B = 200 GB   ⇒ MLE (512 MB)
Java does ~10⁷ String ops/s  ⇒  ~10⁶ s  ⇒  TLE (limit 1.00 s)
```

The multiset has five billion members. It can never be enumerated,
only navigated.

## 4. Optimal approach

Here is the whole machine on a three-character string, so the shapes
are readable. `s = "aba"`.

```
  transition DAG (spell a substring)   suffix-link tree
                                       (chop a leading char)
        a                                    (0) ""
   (0) ---> (1)                             /      \
     \        \ b                       "a"/        \ "b","ab"
    b \        v                          /          \
      +----> (2) --a--> (3)            (1)          (2)
                                         |
                              "ba","aba" |
                                         v
                                        (3)
```

**Read it as:** the DAG on the left is a DFA — follow characters and
you arrive at the state owning that substring. The tree on the right
links each state to the state you reach by deleting the *first*
character, and it is the tree that occurrence counts flow up.

- state `v` owns every string of length `len[link[v]] + 1 … len[v]`
  and all of them share the same set of end positions
- `cnt[v]` — the size of that end-position set, i.e. how many times
  any string of `v` occurs in `s`
- `link[v]` — suffix link, the parent in the right-hand tree

**Occurrence counts.** Mark `cnt = 1` on each state created by
`extend` (a real prefix ends there) and `cnt = 0` on each **clone**
(a clone is a shared middle, not a prefix end). Then push every count
to its suffix parent, processing states in decreasing `len`. That is
one counting sort plus one linear sweep.

**The descent DP.** For state `v` define

```
f[v] = Σ over outgoing edges v --c--> u  of  ( cnt[u] + f[u] )
```

**Read it as:** `f[v]` is the total number of *occurrences*, summed
over every non-empty string you can spell by continuing past `v`.

- the `cnt[u]` term pays for the string that stops exactly at `u`
- the `f[u]` term pays for everything longer
- `f` depends only on the state, never on which string in it you
  arrived by, because the continuations are the same either way

Compute `f` in decreasing `len` order — every transition strictly
increases `len`, so the children are already done.

**The walk.** Sitting at state `v` with a residual `k`, try letters in
order. Edge `v --c--> u` covers a block of `cnt[u] + f[u]` items: the
string ending at `u` first (it is the shortest, hence smallest), then
its extensions. Skip the block or enter it.

```
 step  state   c   cnt   f   block   k in   action
 ----  -----   -   ---   --  -----   -----  -----------------
  1    init    a    4     8    12      10   take 'a', k = 6
  2    "a"     a    2     3     5       6   skip,     k = 1
  3    "a"     b    1     2     3       1   take 'b', k = 0
```

`k` hits 0 right after paying for `ab` itself, so the answer is `ab`.

**The steps.**

1. Build the suffix automaton online, one character at a time.
2. Counting-sort the states by `len`; push `cnt` up the suffix links.
3. Sweep `len` downwards computing `f`.
4. Descend from the start state: for the first `c` whose block
   covers `k`, append `c`, subtract `cnt[u]`, stop if `k ≤ 0`, else
   move to `u` and repeat.

**Invariant.** At the top of each descent step, the characters already
emitted are a prefix of the answer, and `k` is the answer's rank among
the occurrences of strings that extend that prefix.

## 5. Java solution

```java
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

public class Main {

    static int[] len, link, go, cnt;
    static int sz, last;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = io.nextToken();
        long k = io.nextLong();
        int n = s.length;

        int cap = 2 * n + 5;
        len = new int[cap];
        link = new int[cap];
        cnt = new int[cap];
        go = new int[cap * 26];
        Arrays.fill(go, -1);
        sz = 1; last = 0; link[0] = -1;
        for (int i = 0; i < n; i++) extend(s[i] - 'a');

        // states in increasing len, by counting sort
        int[] bk = new int[n + 2];
        for (int v = 0; v < sz; v++) bk[len[v]]++;
        for (int i = 1; i <= n; i++) bk[i] += bk[i - 1];
        int[] ord = new int[sz];
        for (int v = sz - 1; v >= 0; v--) ord[--bk[len[v]]] = v;

        // endpos sizes flow up the suffix links
        for (int i = sz - 1; i >= 1; i--) {
            int v = ord[i];
            cnt[link[v]] += cnt[v];
        }
        // f[v] = occurrences of every proper extension below v
        long[] f = new long[sz];
        for (int i = sz - 1; i >= 0; i--) {
            int v = ord[i];
            long t = 0;
            for (int c = 0; c < 26; c++) {
                int u = go[v * 26 + c];
                if (u >= 0) t += cnt[u] + f[u];
            }
            f[v] = t;
        }

        byte[] out = new byte[n + 1];
        int m = 0, v = 0;
        outer:
        while (true) {
            for (int c = 0; c < 26; c++) {
                int u = go[v * 26 + c];
                if (u < 0) continue;
                long block = cnt[u] + f[u];
                if (k > block) { k -= block; continue; }
                out[m++] = (byte) ('a' + c);
                k -= cnt[u];         // the string ending here itself
                if (k <= 0) break outer;
                v = u;
                continue outer;
            }
            break;                   // unreachable for valid k
        }
        out[m++] = '\n';
        OutputStream os = new BufferedOutputStream(
                System.out, 1 << 16);
        os.write(out, 0, m);
        os.flush();
    }

    static void extend(int c) {
        int cur = sz++;
        len[cur] = len[last] + 1;
        cnt[cur] = 1;                // a real prefix ends here
        int p = last;
        while (p != -1 && go[p * 26 + c] == -1) {
            go[p * 26 + c] = cur;
            p = link[p];
        }
        if (p == -1) {
            link[cur] = 0;
        } else {
            int q = go[p * 26 + c];
            if (len[p] + 1 == len[q]) {
                link[cur] = q;
            } else {
                int cl = sz++;       // split q into clone + q
                len[cl] = len[p] + 1;
                link[cl] = link[q];
                System.arraycopy(go, q * 26, go, cl * 26, 26);
                while (p != -1 && go[p * 26 + c] == q) {
                    go[p * 26 + c] = cl;
                    p = link[p];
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

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) { len = 0; return -1; }  // EOF sticks
            }
            return buf[ptr++];
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        byte[] nextToken() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            byte[] t = new byte[1 << 12];
            int k = 0;
            while (c > ' ') {
                if (k == t.length) t = Arrays.copyOf(t, k << 1);
                t[k++] = (byte) c;
                c = read();
            }
            return Arrays.copyOf(t, k);
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁵ |
|---|---|---|---|
| Sort the whole multiset | `O(n² log n)` | `O(n³)` B | 200 GB, MLE |
| SA + LCP block walk | `O(n log n)` | `O(n)` | wrong answer |
| Suffix automaton + descent | `O(n·σ)` | `O(n·σ)` | 0.12 s, AC |

`σ = 26`. The `go` table is `2n · 26` ints ≈ 21 MB at `n = 10⁵` —
the dominant allocation, and comfortably inside 512 MB. Measured:
`a`×10⁵ → 0.12 s, random binary → 0.10 s, random 26-letter → 0.09 s.

## 7. Gotchas

- **Clones get `cnt = 0`.** A clone is a split of an existing state,
  not the end of a new prefix. Give it `cnt = 1` and every occurrence
  count above it inflates, silently shifting the answer.
- **`k` and `f` are `long`.** The multiset has `5·10⁹` members;
  `f[init]` is exactly `n(n+1)/2`. An `int` here wraps negative and
  the descent walks off into nonsense.
- **Order the states with a counting sort on `len`, not a DFS.** The
  suffix-link tree can be a path of `2·10⁵` nodes — trap 5 in
  00-Java-Toolkit.md. The counting sort is three lines and `O(n)`.
- **`cnt` must be fully propagated before `f` starts.** They are two
  sweeps in opposite directions over the same `ord`: `cnt` flows up
  suffix links, `f` flows back along transitions. Fusing them leaves
  `cnt` half-filled.
- **Subtract `block` when skipping, `cnt[u]` when taking.** Skipping
  discards the whole subtree; taking pays only for the string that
  stops at `u`, since its extensions are still candidates.
- **Flat `int[] go` of size `26·cap`, not `int[cap][26]`.** Two
  hundred thousand small arrays cost a header each and wreck locality
  in the `extend` inner loop.

## 8. Interview angle

- The probe is whether you know a structure that stores *all*
  substrings in linear space. Name the suffix automaton, state the
  `2n - 1` bound, and say the sentence that matters: every path from
  the start spells one distinct substring and its state knows the
  occurrence count.
- The follow-up is usually the endpos-equivalence argument — why all
  strings in a state share an occurrence count, and why a clone is
  needed when `len[p] + 1 ≠ len[q]`. Draw the suffix-link tree.
- Next follow-up: "count distinct substrings" is
  `Σ (len[v] - len[link[v]])` on the same automaton, and "how many
  times does pattern `p` occur" is `cnt` of the state you land in
  after reading `p` — both free once the automaton is built.
- A suffix array can also do this problem, but you need, for each
  suffix and each prefix length, the width of its matching SA
  interval — a monotonic-stack sweep over the LCP array. Worth
  mentioning as the alternative; the automaton is the clean answer.
