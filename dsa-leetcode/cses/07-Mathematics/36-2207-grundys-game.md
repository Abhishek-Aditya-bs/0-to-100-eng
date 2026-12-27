# 36. Grundy's Game

> **CSES 2207** · [Task page](https://cses.fi/problemset/task/2207)
> **Difficulty** ★★★★★ · **Pattern** Grundy numbers, `mex` over splits
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required — up to `10⁵` queries and answer lines

## 1. The problem

One heap of `n` coins. A move picks a heap and splits it into **two
non-empty heaps of different sizes**. Heaps accumulate; every heap is
splittable by the same rule. The player who makes the last move wins.
Report the winner for each of `t` starting heap sizes.

**Input.** Line 1: `t`. Then `t` lines, each with one integer `n`.

**Output.** `first` or `second` per test, lower case.

| Quantity | Range |
|---|---|
| `t` (tests) | `1 ≤ t ≤ 10⁵` |
| `n` (initial heap) | `1 ≤ n ≤ 10⁶` |
| split rule | two parts, both `≥ 1`, **unequal** |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
3
6
7
8

Output:
first
second
first
```

A heap of 7 is lost for the mover: its three splits are `1+6`, `2+5`
and `3+4`, and §4 shows all three hand back a winning position.

## 2. What is really being asked

**One move turns one game into two.** That is what makes this file
different from 33–35. After the first split you are no longer looking
at "a heap", you are looking at a **sum of independent games**, and a
single `W`/`L` bit cannot be combined across a sum. You need the whole
Grundy number.

**So the recurrence is `mex` over XOR of parts.**

```
G(n) = mex{ G(a) XOR G(n−a) : 1 ≤ a < n−a }
```

**Read it as:** each legal split gives two independent heaps; by
Sprague–Grundy their combined value is the XOR of their values; the
heap's own value is the smallest non-negative integer no split can
produce.

- `mex S` — smallest non-negative integer not in `S`
- `a < n−a` — enforces both "unequal parts" and "count each split once"

**The starting position is a single heap**, so the answer is simply
`G(n) ≠ 0 ⇒ first`.

**And then the real problem appears: that recurrence is `O(n)` per
value.** At `n = 10⁶` the full table costs `5·10¹¹` operations. The
task is not "know Sprague–Grundy" — it is "know Sprague–Grundy, then
notice something about the table that lets you stop computing it".

## 3. Brute force

Fill `G[1 … n]` with the recurrence above, then answer each query.
This is the *correct* algorithm; it is only the size that kills it.

**Cost.** Time `O(n²)`, space `O(n)`.

```
Σ over n of n/2 splits = n²/4 = (10⁶)²/4 = 2.5·10¹¹ probes
Java does ~10⁸ simple ops/s  ⇒  ~2500 s  ⇒  TLE (limit 1.00 s)
```

The usual escape for a game like this is **eventual periodicity** —
tabulate a few thousand values, detect a repeating block, extrapolate.
It works beautifully for Kayles, whose Grundy sequence is periodic with
period 12 from `n = 72` onward. It does **not** work here: Grundy's
game is the famous counterexample, tabulated into the billions with no
period ever found.

So neither "compute it all" nor "find the period" is available. The way
through is narrower and stranger, and it is the next section.

## 4. Optimal approach

**Step 1 — compute the first few by hand.** `·` means the split is not
legal. Base cases fall out for free: a heap of 1 cannot split at all,
and a heap of 2 only splits into `1+1`, which is banned for being
equal.

```
  n   legal splits a+b (a<b)     XOR of the parts     G(n)
  ──────────────────────────────────────────────────────────
  1   none                       { }                   0
  2   1+1 is equal — illegal     { }                   0
  3   1+2                        {0^0}     = {0}       1
  4   1+3                        {0^1}     = {1}       0
  5   1+4, 2+3                   {0^0, 0^1} = {0,1}    2
  6   1+5, 2+4                   {0^2, 0^0} = {2,0}    1
  7   1+6, 2+5, 3+4              {1, 2, 1} = {1,2}     0
  8   1+7, 2+6, 3+5              {0, 1, 3}             2
```

**Step 2 — read the two sample answers straight off it.**

```
  n = 6 : G = 1 ≠ 0  ⇒ first   winning move 2+4 → 0 ^ 0 = 0
  n = 7 : G = 0      ⇒ second  options {1,2}: no split reaches 0
  n = 8 : G = 2 ≠ 0  ⇒ first   winning move 1+7 → 0 ^ 0 = 0
```

For `n = 7` the mex is over `{1, 2}`: zero is absent, so `G(7) = 0` and
every move from 7 lands on a non-zero value. That is the definition of
a losing position.

**Step 3 — look at *where the zeros are*, not at the values.** Tabulate
`G` and list every `n` with `G(n) = 0`:

```
    1    2    4    7   10   20   23   26   50   53
  270  273  276  282  285  288  316  334  337  340
  346  359  362  365  386  389  392  566  630  633
  636  639  673  676  682  685  923  926  929  932
 1222
```

**Forty-one values, and the last one is 1222.** Beyond 1222 the Grundy
number is never zero again — verified here by direct computation over
the *entire* input range `n ≤ 10⁶`, and in the literature far beyond
that. It is an empirical fact, not a theorem: no proof is known, which
is precisely why the problem is interesting.

**Step 4 — the algorithm that follows.** Pick a cut-off `B` comfortably
past 1222 but small enough that `B²/4` fits the time budget.

```
  B = 10 000   ⇒  B²/4 = 2.5·10⁷ probes  ⇒  ~0.05 s in Java
  B / 1222     ≈ 8×  headroom past the last known zero

  answer(n) =  G[n] ≠ 0        when n ≤ B      (table lookup)
            =  first           when n > B      (no zeros up there)
```

**Step 5 — make `mex` cheap with a stamp array.** Clearing a `boolean`
scratch per `n` would cost another `O(B · maxG)`. Instead keep an
`int[] mark` and write the *current* `n` into it; a slot counts as
"seen" only if it holds today's stamp.

```
  for each n:  for each split a :  mark[ G[a] ^ G[n−a] ] = n
               m = 0; while (mark[m] == n) m++;   G[n] = m
```

**Read it as:** the stamp turns "reset the scratch array" into "change
the value that means true", which is `O(1)`.

**How big must `mark` be?** `G(n)` is a `mex` over at most
`⌊(n−1)/2⌋` options, so `G(n) < B/2 = 5000 < 2¹³` for every `n ≤ B`.
The XOR of two values below `2¹³` is below `2¹³`, so `int[1 << 13]` can
never be indexed out of range — a bound that is *proved*, not measured.

**Invariant.** When the sweep reaches `n`, every `G[1 … n−1]` is final,
so both halves of every split are already known. That is the same
forward-sweep invariant as file 32, now over a two-term recurrence.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    // 1222 is the largest n with G(n) = 0; 10000 is 8x past it
    static final int B = 10_000;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();

        int[] g = new int[B + 1];
        // G(n) < B/2 < 2^13, so XOR of two values fits this array
        int[] mark = new int[1 << 13];
        for (int n = 1; n <= B; n++) {
            // a + a < n enforces unequal parts and no duplicates
            for (int a = 1; a + a < n; a++) {
                mark[g[a] ^ g[n - a]] = n;      // stamp, not reset
            }
            int m = 0;
            while (mark[m] == n) m++;
            g[n] = m;
        }

        int t = io.nextInt();
        while (t-- > 0) {
            int n = io.nextInt();
            boolean first = n > B || g[n] != 0;
            io.println(first ? "first" : "second");
        }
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Full Grundy table | `O(n²)` | `O(n)` | `2.5·10¹¹` — TLE |
| Find the period | — | — | no period exists |
| Table to `B` + cut-off | `O(B² + t)` | `O(B)` | `2.5·10⁷` — AC |

The cut-off buys a factor of `(n/B)² = 10⁴`. It is the only place in
this folder where the winning step is an *observation about the data*
rather than a better algorithm.

## 7. Gotchas

- **"Different number of coins" is the whole game.** Drop that word and
  `G(2) = mex{G(1)^G(1)} = mex{0} = 1` instead of `0`, and every value
  above it shifts. Re-read the statement before trusting a table.
- **`a + a < n`, strictly.** `a + a <= n` would allow the equal split;
  `a < n` would enumerate every split twice (harmless for `mex`, but it
  doubles the runtime you carefully budgeted).
- **Stamp, do not clear.** `Arrays.fill(mark, false)` inside the outer
  loop turns `O(B²/4)` into `O(B²/4 + B·8192)` and costs more than the
  algorithm itself.
- **Do not size `mark` by guesswork.** The measured maximum Grundy value
  below 10 000 is 101, but the *provable* bound is `B/2`. Size by the
  proof; an `ArrayIndexOutOfBoundsException` on test 7 is a miserable
  way to learn this.
- **`n > B` must answer `first`, never `second`.** The default has to be
  the *winning* verdict, because zeros are the rare exception. Inverting
  this passes the samples (`6, 7, 8` are all `≤ B`) and fails on large
  input.
- **`t` is up to `10⁵`** — one `StringBuilder`, one flush (trap 2). And
  build the table **once**, before the query loop, not per query.

## 8. Interview angle

- The probe is whether you notice that **a splitting move creates a sum
  of games**, so the `W`/`L` bit of files 32–33 is not enough and you
  must carry the full Grundy number. Saying "after the split the heaps
  are independent, so I XOR their Grundy values" is the unlock.
- The follow-up is **"how do you handle `n = 10⁶` when the recurrence is
  quadratic?"** The honest senior answer names all three options —
  closed form, eventual periodicity, empirical cut-off — and explains
  why only the third survives here. Admitting that the justification is
  computational rather than a proof is a *strength*; pretending you have
  a theorem is not.
- A good interviewer will then ask **"what is special about Grundy's
  game?"** It is the standard counterexample to the folklore that
  octal-game Grundy sequences are eventually periodic. Kayles has period
  12 from `n = 72`; this one has been pushed into the billions with
  nothing found.
- Transfers less to LeetCode than to the general skill of **tabulate,
  inspect, then prove or bound** — the same instinct behind spotting a
  period in a modular sequence or a fixed point in an iterated map.
