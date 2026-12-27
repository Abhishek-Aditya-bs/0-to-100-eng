# 01. Word Combinations

> **CSES 1731** · [Task page](https://cses.fi/problemset/task/1731)
> **Difficulty** ★★★★☆ · **Pattern** Trie walk + prefix DP
> **LeetCode cousin** Word Break II (LC 140) — count, never list
> **Harness** FastIO required

---

## 1. The problem

You get a string `s` of lowercase letters and a dictionary of `k`
distinct lowercase words. Count the ways to write `s` as a
concatenation of dictionary words; a word may be reused any number of
times. Print the count modulo `10⁹ + 7`.

**Input.** Line 1: the string `s`. Line 2: the integer `k`. Then `k`
lines, one dictionary word each.

**Output.** One integer — the number of decompositions, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, the length of `s` | `1 ≤ n ≤ 5000` |
| `k`, dictionary size | `1 ≤ k ≤ 10⁵` |
| Σ of all word lengths | `≤ 10⁶` |
| Alphabet | `a … z` only |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
ababc
4
ab
abab
c
cb

Output
2
```

The splits are `ab + ab + c` and `abab + c`. The word `cb` never lines
up with a legal cut, so it contributes nothing.

---

## 2. What is really being asked

**This is a path-counting DP over prefixes wearing a dictionary
costume.** Let `dp[i]` be the number of ways to build the first `i`
characters. Then `dp[0] = 1` and `dp[j] = Σ dp[i]` over every `i < j`
such that `s[i … j−1]` is a dictionary word. The answer is `dp[n]`.
That recurrence is five minutes of work and is not the problem.

**The problem is the membership test.** The recurrence asks, for each
pair `(i, j)`, "is this substring a word?" There are `n²/2 ≈ 1.25·10⁷`
pairs. Anything that costs `O(length)` per pair — `substring` plus a
`HashSet`, or a scan over the dictionary — multiplies that by the word
length and dies.

**A trie collapses the whole inner question into one walk.** Fix the
start `i` and walk the trie letter by letter through `s[i], s[i+1], …`.
Every node you land on *is* the answer for one `j`, and the instant the
next letter has no child you can stop: no dictionary word starts at `i`
and runs past that point. One pointer chase per character, no
allocation, no hashing.

---

## 3. Brute force

**What you say out loud first:** "For each cut position `j`, loop over
the whole dictionary; for every word `w` that fits, check whether `s`
ends with `w` at `j`, and if so add `dp[j − |w|]`." It is obviously
correct and needs no data structure at all.

**Cost.** Time `O(n · Σ|w|)`, space `O(Σ|w|)`. The arithmetic:

```
positions j         = 5000
chars compared / j  = Σ|w| = 10⁶     (worst case, every word tried)
total comparisons   = 5000 × 10⁶ = 5 × 10⁹
Java ≈ 10⁸ ops/s    ⇒  ~50 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** every one of the 5000 cut positions re-reads the entire
one-megabyte dictionary, so the dictionary is scanned 5000 times.

- `Σ|w|` — total length of all dictionary words, bounded at `10⁶`;
  the bound is tight, `10⁵` words of length 10 hits it exactly

**The fix:** stop iterating over words that cannot match. A trie does
that by construction — shared prefixes mean one walk tests every word
still agreeing with `s`, simultaneously.

---

## 4. Optimal approach

Build a trie of the dictionary, then run the prefix DP, using one trie
walk per start index.

```
   dictionary:  ab   abab   c   cb      * = a word ends here

                    root(0)
                  a/       \c
                (1)        (5)*
                b|          b|
                (2)*       (6)*
                a|
                (3)
                b|
                (4)*
```

Node ids follow insertion order. Node `5` is starred *and* has a child
— "`c` is a word" and "`cb` is a word" coexist happily. Now the DP on
`s = ababc`:

```
   s =  a  b  a  b  c
   i =  0  1  2  3  4

   i=0, dp=1 : a(1) b(2)* → dp[2] += 1
               a(3) b(4)* → dp[4] += 1
               'c' has no child under 4 → stop
   i=1, dp=0 : skipped
   i=2, dp=1 : a(1) b(2)* → dp[4] += 1   (dp[4] = 2)
               'c' has no child under 2 → stop
   i=3, dp=0 : skipped
   i=4, dp=2 : c(5)*      → dp[5] += 2
   answer dp[5] = 2
```

**Read it as:** each starred node reached during the walk from `i` is
one dictionary word occurring at `i`, and it pushes `dp[i]` forward to
the position just past that word.

**The steps.**

1. Read `s` into a `char[]`; read all `k` words and sum the lengths of
   those with `|w| ≤ n` — a longer word can never fit inside `s`.
2. Allocate the trie as two flat primitive arrays: `int[] ch` of size
   `26 · (sum + 1)` and `boolean[] end`. Child slot `0` means absent,
   safe because node `0` is the root and is nobody's child.
3. Insert each usable word, setting `end[cur]` at its last node.
4. `dp[0] = 1`. For `i = 0 … n−1`, skip if `dp[i] = 0`; else set
   `cur = 0` and for `j = i … n−1` descend by `s[j]`, breaking the
   instant the child is `0`, and on `end[cur]` do `dp[j+1] += dp[i]`
   modulo `10⁹ + 7`. Print `dp[n]`.

**Invariant.** When the outer loop reaches index `i`, `dp[i]` is final
and equals the exact number of decompositions of `s[0 … i−1]`. It holds
because every contribution to `dp[i]` is written from some start
`p < i`, and all such `p` were processed in earlier iterations.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        char[] s = io.next().toCharArray();
        int n = s.length;
        int k = io.nextInt();

        String[] w = new String[k];
        int nodes = 1;                    // node 0 is the root
        for (int i = 0; i < k; i++) {
            w[i] = io.next();
            if (w[i].length() <= n) nodes += w[i].length();
        }

        int[] ch = new int[nodes * 26];   // 0 means "no child"
        boolean[] end = new boolean[nodes];
        int cnt = 1;
        for (int i = 0; i < k; i++) {
            int len = w[i].length();
            if (len > n) continue;        // cannot fit inside s
            int cur = 0;
            for (int j = 0; j < len; j++) {
                int c = w[i].charAt(j) - 'a';
                if (ch[cur * 26 + c] == 0) ch[cur * 26 + c] = cnt++;
                cur = ch[cur * 26 + c];
            }
            end[cur] = true;
        }

        long[] dp = new long[n + 1];
        dp[0] = 1;
        for (int i = 0; i < n; i++) {
            if (dp[i] == 0) continue;     // adds nothing downstream
            int cur = 0;
            for (int j = i; j < n; j++) {
                cur = ch[cur * 26 + (s[j] - 'a')];
                if (cur == 0) break;      // no word continues here
                if (end[cur]) dp[j + 1] = (dp[j + 1] + dp[i]) % MOD;
            }
        }
        io.println(dp[n]);
        io.flush();
    }

    // ---------- reusable harness ----------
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

Let `L = Σ|w| ≤ 10⁶` and `n ≤ 5000`.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Scan dictionary per cut | `O(n·L)` | `O(L)` | ~50 s — TLE |
| Rolling hash + HashSet | `O(n²)` boxed | `O(k)` | ~2 s — risky |
| Trie walk + DP | `O(L + n²)` | `O(26·L)` | ~0.15 s — AC |

The trie's `26·L` ints is the real cost — `26 × 10⁶ × 4 B ≈ 104 MB`,
comfortable inside 512 MB, but only as a **flat `int[]`**.

---

## 7. Gotchas

- **Never build the trie out of objects.** A `Node` class holding a
  `Node[26]` costs ~120 bytes of header and reference per node; at
  `10⁶` nodes that is well over a gigabyte and an instant MLE. Two flat
  primitive arrays, indexed `cur * 26 + c`, is the only shape that fits.
- **Skipping `dp[i] == 0` is safe, but for a subtle reason.** A true
  count can be a nonzero multiple of `10⁹ + 7` and still store as `0`.
  Skipping is still correct because the contribution it would make is
  `dp[i] ≡ 0`, which changes nothing modulo the prime. It is a speed
  hack, not a correctness assumption about reachability.
- **Size and insert from the same subset.** Words longer than `n`
  cannot match; if you skip them when counting nodes but insert them
  anyway, the trie overruns the array you allocated.
- **`dp` must be `long`.** Two values below `10⁹ + 7` sum to just under
  `2.15·10⁹`, which overflows a signed `int` by a hair. Add in `long`,
  then reduce.
- **`Scanner` reading `10⁵` words is a TLE** before your algorithm
  runs one instruction — trap 1 in `00-Java-Toolkit.md`. And read `s`
  *before* `k`: the string is on line 1.

---

## 8. Interview angle

- **The probe is the membership test, not the recurrence.** Everyone
  writes `dp[j] = Σ dp[i]`. The signal is whether you notice it hides
  `O(n²)` substring queries and reach for a prefix structure instead of
  `s.substring(i, j)`, which allocates a fresh `char[]` every call.
- **The standard follow-up: "now `n = 10⁶`."** `O(n²)` is dead, so you
  run the string through an **Aho-Corasick** automaton — the same trie
  plus failure links — and at each position walk the output-link chain
  to enumerate every word ending there. That is `O(n + L + occ)`.
  The DP recurrence does not change at all; only the oracle does.
- **"Now print one decomposition."** Store, alongside `dp`, the first
  predecessor that reached each `j` and walk back from `n`. Counting
  and reconstructing share the identical DP — LC 139 versus LC 140.
- **Transfers to:** Word Break (LC 139/140), Concatenated Words
  (LC 472), Replace Words (LC 648) — this trie, different aggregation.
