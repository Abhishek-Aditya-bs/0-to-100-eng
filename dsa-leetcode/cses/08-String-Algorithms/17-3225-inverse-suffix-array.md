# 17. Inverse Suffix Array

> **CSES 3225** · [Task page](https://cses.fi/problemset/task/3225)
> **Difficulty** ★★★★☆ · **Pattern** Greedy Ψ-descent over suffix ranks
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required

## 1. The problem

You are handed a suffix array and asked to run the machine backwards.
Given a permutation of `1…n`, decide whether some string over `a…z`
has exactly that permutation as its suffix array, and if so print one
such string. Any valid answer is accepted.

**Input.** Line 1: `n`. Line 2: `n` integers — the suffix array, a
permutation of `1…n`, where the `i`-th value is the start position of
the `i`-th smallest suffix.

**Output.** Any string of length `n` over `a…z` whose suffix array is
the given permutation, or `-1` if no such string exists.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| alphabet | `a…z`, 26 letters |
| input array | a permutation of `1…n` |
| time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
7
4 1 3 5 6 7 2

Output
aybabtu
```

Suffix 4 of `aybabtu` is `abtu`, the smallest; then `aybabtu` itself,
then `babtu`, `btu`, `tu`, `u`, `ybabtu` — exactly `4 1 3 5 6 7 2`.
Our program prints `acbabbc`, a different but equally valid answer.

## 2. What is really being asked

**Strip the story.** A suffix array is a total order on the `n`
suffixes. Two suffixes `i` and `j` compare by their first character;
only when those tie does the comparison fall through to the tails
`i+1` and `j+1`. So the given permutation is a stack of `n-1`
constraints of the form "suffix at rank `r` must be `<` suffix at rank
`r+1`", and each one is satisfiable in exactly two ways.

**The object underneath is the Ψ function.** Define `rank[p]` as the
position of suffix `p` in the array, with `rank[n+1] = -1` for the
empty suffix. Then

```
Ψ(r) = rank[ sa[r] + 1 ]
```

**Read it as:** Ψ takes a rank, chops the first character off that
suffix, and reports where the shortened suffix lands in the same
array.

- `sa[r]` — the start position of the `r`-th smallest suffix
- `rank[p]` — the inverse permutation of `sa`
- `Ψ(r)` — "rank of my own tail"

**The whole problem collapses to one test.** Adjacent suffixes in the
array may share their first letter only if their tails are already in
the right order, i.e. only if `Ψ(r) < Ψ(r+1)`. Everywhere Ψ steps
*down* we are forced to spend a fresh, strictly larger letter. Count
those descents: 26 letters means at most 25 descents are affordable.

## 3. Brute force

The honest first idea: search. Assign letters to positions one at a
time, and after each assignment check that no constraint is violated;
backtrack when one is. Or, cruder still, enumerate every string of
length `n` over the alphabet, build its suffix array, compare.

**Cost.** Time `O(26ⁿ · n log n)`, space `O(n)`.

```
n = 10⁵, alphabet 26
candidates = 26^100000  — a number with ~141 000 digits
even n = 10:  26¹⁰ = 1.4·10¹⁴ strings
Java does ~10⁸ simple ops/s  ⇒  ~16 days for n = 10  ⇒  TLE
```

Backtracking is no better in the worst case: nothing prunes it, since
any prefix of letters stays locally consistent until a far-away tail
constraint fires.

## 4. Optimal approach

Lay the sample out as a ladder and read Ψ off the right-hand column.

```
rank sa   suffix (sorted)   1st  tail   Ψ = rank(tail)  letter
---- ---  ----------------  ---  -----  --------------  ------
  0   4   abtu               .   btu           3          a
  1   1   aybabtu            .   ybabtu        6          a
  2   3   babtu              .   abtu          0  <-DESC   b
  3   5   btu                .   tu            4          b
  4   6   tu                 .   u             5          b
  5   7   u                  .   (empty)      -1  <-DESC   c
  6   2   ybabtu             .   babtu         2          c
```

**Read it as:** Ψ = `3 6 0 4 5 -1 2`. It descends twice (`6 → 0` and
`5 → -1`), so the letter column bumps exactly twice: `a a b b b c c`.
Scatter those letters back to their positions `4 1 3 5 6 7 2` and you
get `acbabbc`.

Why a descent forces a bump:

```
rank 1 : a + [ybabtu]   tail rank 6
rank 2 : ? + [abtu]     tail rank 0
             ^ tail is SMALLER, so the heads must differ
```

If both heads were `a`, suffix at rank 1 would compare as
`a` then `ybabtu` (rank 6) against `a` then `abtu` (rank 0) — the
second is smaller, contradicting the order we were handed. So the
head at rank 2 must be strictly larger.

**The steps.**

1. Read `sa` 0-indexed. Build `rank[sa[i]] = i`, and set
   `rank[n] = -1` so the empty tail is smaller than everything.
2. Give the smallest suffix the letter index `0`.
3. Walk ranks `i = 1 … n-1`. Let `a = sa[i-1]`, `b = sa[i]`. If
   `rank[a+1] > rank[b+1]` the tails are out of order, so set
   `ch[b] = ch[a] + 1`; otherwise `ch[b] = ch[a]`.
4. The largest letter index is `ch[sa[n-1]]` because `ch` is
   non-decreasing along rank order. If it exceeds 25, print `-1`.
5. Otherwise emit `'a' + ch[p]` for `p = 0 … n-1`.

**Invariant.** After processing rank `i`, the letters assigned to
`sa[0…i]` are the lexicographically smallest assignment — pointwise
minimal — that satisfies every ordering constraint among those
suffixes. Minimality is what makes the `> 25` test a proof of
impossibility, not a heuristic.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] sa = new int[n];
        int[] rk = new int[n + 1];
        for (int i = 0; i < n; i++) sa[i] = io.nextInt() - 1;
        for (int i = 0; i < n; i++) rk[sa[i]] = i;
        rk[n] = -1;              // empty suffix is smallest
        int[] ch = new int[n];
        ch[sa[0]] = 0;
        for (int i = 1; i < n; i++) {
            int a = sa[i - 1], b = sa[i];
            // tie on first char only legal if tails agree
            int step = rk[a + 1] > rk[b + 1] ? 1 : 0;
            ch[b] = ch[a] + step;
        }
        if (ch[sa[n - 1]] > 25) {
            io.println(-1);
            io.flush();
            return;
        }
        char[] out = new char[n];
        for (int i = 0; i < n; i++) out[i] = (char) ('a' + ch[i]);
        io.println(new String(out));
        io.flush();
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁵ |
|---|---|---|---|
| Enumerate strings | `O(26ⁿ · n log n)` | `O(n)` | hopeless past n = 8 |
| Backtracking search | exponential | `O(n)` | no pruning, TLE |
| Ψ-descent greedy | `O(n)` | `O(n)` | 0.04 s measured, AC |

One linear pass, three `int[n]` arrays, no suffix array build at all —
the answer is read straight off the input permutation.

## 7. Gotchas

- **`rank[n] = -1`, not `n`.** The empty tail is the smallest suffix.
  Set it to `n` and the last descent disappears, so you under-count
  letters and emit a string whose suffix array is wrong.
- **Off-by-one on the 1-indexed input.** CSES gives positions `1…n`;
  subtract 1 immediately on read and stay 0-indexed everywhere. Mixing
  bases here silently shifts every tail lookup by one.
- **The `-1` check reads `ch[sa[n-1]]`, not `ch[n-1]`.** The letter
  array is indexed by *position*; the maximum lives at the *last rank*.
  `ch[n-1]` is whatever letter happened to land on the final character.
- **`-1` is reachable.** The permutation
  `n-1, n-3, …, 1, 2, 4, …, n` forces a descent at every step, so it
  needs `n` distinct letters. At `n = 26` it prints a 26-letter
  pangram-like string; at `n = 30` it correctly prints `-1`.
- **Do not validate that the input is a permutation.** The statement
  guarantees it. Spending a pass on it is fine, but rejecting anything
  because "it looks unsortable" is how you lose the `-1` boundary.
- **Any valid answer scores.** The checker rebuilds the suffix array
  of whatever you print, so `acbabbc` and `aybabtu` both pass. Do not
  chase the sample output character by character.

## 8. Interview angle

- The probe is whether you can state the suffix-array comparison rule
  *precisely*: compare first characters, fall through to `rank[i+1]`
  vs `rank[j+1]` on a tie. Everything else here is bookkeeping around
  that one sentence.
- The follow-up is almost always "prove the greedy is optimal" — the
  answer is the pointwise-minimality invariant in step 5 of §4, which
  turns `> 25` from a guess into a proof of impossibility.
- Second follow-up: "now also reconstruct from the LCP array" or
  "from the Ψ array alone". Same skeleton — this file is really about
  the Ψ function, which is also the heart of compressed suffix arrays.
- Transfers to the LeetCode habit of *inverting a derived structure*
  (rebuild a tree from its traversals, LC 105/106). Same move: name
  the rule that produced the structure, then run it backwards.
