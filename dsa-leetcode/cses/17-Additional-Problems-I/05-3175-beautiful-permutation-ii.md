# 05. Beautiful Permutation II

> **CSES 3175** · [Task page](https://cses.fi/problemset/task/3175)
> **Difficulty** ★★★★★ · **Pattern** Greedy with a period-5 endgame
> **LeetCode cousin** none — pure CP (nearest: Beautiful Arrangement II, 667)
> **Harness** FastIO required

---

## 1. The problem

A permutation of `1, 2, …, n` is **beautiful** if no two adjacent
elements differ by exactly 1. Print the **lexicographically minimal**
beautiful permutation, or `NO SOLUTION` if none exists.

**Input** — one integer `n`.

**Output** — the permutation on one line, or `NO SOLUTION`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Output size | up to `10⁶` numbers (~7 MB) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
5            1 3 5 2 4

Input        Output
3            NO SOLUTION
```

For `n = 5`, `|1-3| = |3-5| = 2`, `|5-2| = 3`, `|2-4| = 2` — all
differences avoid 1, and no permutation starting `1 2 …` or `1 3 4 …`
is legal. For `n = 3` all six permutations contain an adjacent pair
differing by 1.

---

## 2. What is really being asked

**Classify it first: this is a construction problem, and a hard one.**
It sits with [14 — Construction Problems], one shelf above its own
easier sibling — CSES 1642 *Beautiful Permutation* in
[01 — Introductory Problems] — which asks only for **some** beautiful
permutation and is answered in one line by "all evens, then all odds".

**"Lexicographically minimal" is what makes it hard.** A one-shot
construction no longer suffices: you must also know that no earlier
choice was available, which is a claim about every prefix.

**Say the honest thing: there is no technique here.** No DP, no graph,
no number theory. You solve this by **generating small answers with a
brute force, staring at them, and finding the period**. That is a real
competitive-programming skill, and CSES's low solve count on this task
measures how uncomfortable it is for people who want an algorithm to
apply.

**The reframe.** Lexicographic minimality *is* a greedy: take the
smallest unused value that (a) does not differ by 1 from the previous
one and (b) leaves a completable remainder. Clause (b) normally makes
greedy expensive; §4 shows it never bites here until the last four
positions, so the greedy is clause (a) plus a fixed endgame table.

---

## 3. Brute force

**The honest first idea.** Backtracking. Fill positions left to right,
always trying the smallest unused legal value, and undo on failure. The
first complete permutation you reach *is* the lexicographic minimum.

**Cost.** Time `O(n!)` worst case, space `O(n)`.

```
n = 10⁶  ⇒  n! is beyond astronomical
even n = 20 has 20! ≈ 2.4 × 10¹⁸ permutations
Java does ~10⁸ simple ops/s  ⇒  ~760 years  ⇒  TLE (limit 1.00 s)
```

**Read it as:** hopeless at the stated bound — but instant up to
`n ≈ 45`, which is exactly what you should run. This is the rare
problem where **the brute force is a research tool, not a submission**.

- `n!` — permutations of `n` symbols

**What it prints**, for `n = 1 … 14`:

```
 1   1
 2   NO SOLUTION
 3   NO SOLUTION
 4   2 4 1 3
 5   1 3 5 2 4
 6   1 3 5 2 4 6
 7   1 3 5 2 6 4 7
 8   1 3 5 2 6 8 4 7
 9   1 3 5 2 4 7 9 6 8
10   1 3 5 2 4 6 8 10 7 9
11   1 3 5 2 4 6 8 10 7 9 11
12   1 3 5 2 4 6 8 10 7 11 9 12
13   1 3 5 2 4 6 8 10 7 11 13 9 12
14   1 3 5 2 4 6 8 10 7 9 12 14 11 13
```

**Read it as:** every answer from `n = 5` up starts `1 3 5 2 …`, and
the answers for `n = 10, 11` are honest prefixes of the one for
`n = 15`. Something periodic is going on, and the endings depend on
`n mod 5`. That is the whole discovery.

---

## 4. Optimal approach

**Step 1 — run the greedy by hand and watch it fall into a rhythm.**
Ignore feasibility entirely; just take the smallest unused value that
is not one away from the previous one.

```
 1    (smallest of all)
 3    (2 is one away from 1)
 5    (2 and 4 are one away from 3)
 2    (3 free — 5 and 2 differ by 3)
 4  6  8  10       (7 and 9 keep getting skipped: one away)
 7  9  11 13 15    (now 7 is legal — 10 and 7 differ by 3)
 12 14 16 18 20
 17 19 21 23 25
 22 24 26 28 30    …
```

**Read it as:** after a three-element head `1 3 5`, the sequence falls
into **blocks of five**, and block `j` is
`5j-3, 5j-1, 5j+1, 5j+3, 5j+5`.

- `j` — block number, `j = 1, 2, 3, …`
- block 1 is `2 4 6 8 10`, block 2 is `7 9 11 13 15`

**Step 2 — the invariant that makes it repeat.** Write `S` for this
infinite greedy sequence.

> **After block `j` is placed:** the used values are exactly
> `{1 … 5j+1} ∪ {5j+3, 5j+5}`, the last placed value is `5j+5`, and
> the only unused values below the frontier are `5j+2` and `5j+4`.

**Base**, `j = 0` (just the head `1 3 5`): used `= {1} ∪ {3, 5}`, last
`= 5`, leftovers `2` and `4`. ✓

**Induction.** From last `= 5j+5`, the greedy is forced five times:

```
 5j+4 is one away from 5j+5   ⇒ take 5j+2       (diff 3)
 5j+3 is used                 ⇒ take 5j+4       (diff 2)
 5j+5 is used                 ⇒ take 5j+6       (diff 2)
 5j+7 is one away from 5j+6   ⇒ take 5j+8       (diff 2)
 5j+7, 5j+9 are one away      ⇒ take 5j+10      (diff 2)
```

**Read it as:** the two stranded low values get picked up first, then
the frontier advances by skipping every other integer — stranding
exactly two new values, `5j+7` and `5j+9`. The invariant reproduces
itself at `j+1`, with always exactly two leftovers.

**Step 3 — why no lookahead is needed in the middle.** After every
block the unused set is `{5j+2, 5j+4}` plus the untouched run
`5j+6 … n`. While that run holds five or more fresh integers the next
block completes and the invariant survives, so greedy can only strand
a value in the last four positions.

**Step 4 — the endgame, one case per residue.** Let `k = ⌊n/5⌋`. After
block `k-1` the last placed value is `5k`, and the unused set is
`{5k-3, 5k-1} ∪ {5k+1, …, n}` — between 2 and 6 values. Solve each
case by hand:

| `n mod 5` | unused after `5k` | lexicographically minimal finish |
|---|---|---|
| 0 | `5k-3, 5k-1` | `5k-3, 5k-1` (greedy) |
| 1 | `5k-3, 5k-1, 5k+1` | `5k-3, 5k-1, 5k+1` (greedy) |
| 2 | `+ 5k+2` | `5k-3, 5k+1, 5k-1, 5k+2` |
| 3 | `+ 5k+2, 5k+3` | `5k-3, 5k+1, 5k+3, 5k-1, 5k+2` |
| 4 | `+ 5k+2 … 5k+4` | `5k-3, 5k-1, 5k+2, 5k+4, 5k+1, 5k+3` |

**Worked case `n mod 5 = 2`**, the smallest surprise. Greedy wants
`5k-3, 5k-1, 5k+1, 5k+2`, but the last two differ by 1 — and every
continuation after `5k-1` fails the same way. Back off: the next legal
value after `5k-3` is `5k+1`, then `5k-1` (differ 2), then `5k+2`
(differ 3). No smaller second element exists, so this is the minimum.

**Step 5 — the impossible cases** are exactly `n = 2` and `n = 3`. For
`n = 1` the adjacency set is empty and `1` is fine; for `n = 4` the
`mod 5 = 4` row with `k = 0` yields `2 4 1 3`, the brute-force answer.
The exception is not an exception.

**Invariant, restated for the code.** Before block `j` is emitted,
`5j-3` and `5j-1` are the only unused values below `5j+1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        if (n == 2 || n == 3) {
            io.println("NO SOLUTION");
            io.flush();
            return;
        }
        io.ensure(8 * n + 16);       // ~7 MB of digits at n = 10^6
        int r = n % 5;
        int m = (r <= 1) ? n : (r == 2 ? n - 3 : n - 4);

        int cnt = 0;                 // elements of S emitted so far
        for (int v = 1; v <= 5 && cnt < m; v += 2) {
            io.emit(v);
            cnt++;
        }
        for (int j = 1; cnt < m; j++) {
            int base = 5 * j - 3;    // block j = base, base+2, ...
            for (int i = 0; i < 5 && cnt < m; i++) {
                io.emit(base + 2 * i);
                cnt++;
            }
        }
        if (r == 2) {
            io.emit(n - 1); io.emit(n - 3); io.emit(n);
        } else if (r == 3) {
            io.emit(n - 2); io.emit(n); io.emit(n - 4);
            io.emit(n - 1);
        } else if (r == 4) {
            io.emit(n - 2); io.emit(n); io.emit(n - 3);
            io.emit(n - 1);
        }
        io.endLine();
        io.flush();
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

        void ensure(int cap)  { sb.ensureCapacity(cap); }
        void emit(int x)      { sb.append(x).append(' '); }
        void println(Object o){ sb.append(o).append('\n'); }

        // turn the last separator into the line break
        void endLine() { sb.setCharAt(sb.length() - 1, '\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Backtracking | `O(n!)` | `O(n)` | research tool only |
| Greedy + feasibility | `O(n²)` | `O(n)` | `10¹²`, TLE |
| Blocks + endgame | `O(n)` | `O(n)` output | ~0.15 s, AC |

The algorithm never allocates an array for the permutation — it streams
the answer straight into the output buffer, so the only real memory
cost is the ~7 MB of digits.

---

## 7. Gotchas

- **`NO SOLUTION` is exactly `n ∈ {2, 3}`.** `n = 1` prints `1` and
  `n = 4` prints `2 4 1 3`; a guard written as `n < 5` gets both wrong.
- **`n = 4` has `m = 0`** — the `S`-prefix is empty and the whole answer
  is the endgame row. Both emit loops must be guarded by `cnt < m` so
  they run zero times.
- **Match the residue to the right tail length.** `r = 2` appends three
  values, `r ∈ {3, 4}` append four; using `n - 4` for `r = 2` drops a
  value and the output stops being a permutation.
- **Pre-size the output buffer.** `10⁶` numbers averaging seven digits
  is ~7 MB; letting `StringBuilder` double from 16 chars roughly
  triples peak memory. One `println` per element is a guaranteed TLE
  (trap 2).
- **`endLine` assumes at least one value was emitted** — true for every
  `n` that reaches it, but it is what breaks first if you extend the
  special cases.

---

## 8. Interview angle

- **The probe is your reaction to having no technique.** The right
  first move, said out loud before theorising, is "let me brute-force
  `n ≤ 12` and look at the answers". A construction problem tests
  whether you generate data or freeze.
- **The follow-up is "prove the period is 5".** Have the invariant
  ready: each block strands exactly two low values, greedy picks them
  up, the frontier advances by five. Four lines of induction.
- **The second follow-up: "why is greedy safe without lookahead?"**
  The untouched tail is always an unbroken run of consecutive integers,
  and any run of five or more absorbs the next block. Feasibility only
  binds in the last four slots.
- **Transfers to** LeetCode 667 (Beautiful Arrangement II) and 1849 —
  and, more usefully, to the general habit: *lexicographically smallest
  X* means greedy plus a feasibility oracle, and the whole game is
  making that oracle `O(1)`.
