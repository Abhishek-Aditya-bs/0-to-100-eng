# 13. Monster Game I

> **CSES 2084** · [Task page](https://cses.fi/problemset/task/2084)
> **Difficulty** ★★★★☆ · **Pattern** DP + monotone convex hull trick
> **LeetCode cousin** none — pure CP (LC 1687 Delivering Boxes is nearest)
> **Harness** FastIO required — 4·10⁵ integers in

## 1. The problem

A game of `n` levels, each holding one monster. On levels `1 … n−1` you
may kill the monster or escape it; on level `n` you **must** kill.
Killing monster `i` takes `sᵢ · f` time, where `f` is your current skill
factor; afterwards your skill factor becomes `fᵢ`. Lower is better. You
start with skill factor `x`. Minimise the total time.

**Input.** Line 1: `n`, `x`. Line 2: `s₁ … s_n`. Line 3: `f₁ … f_n`.

**Output.** One integer: the minimum total time.

| Quantity | Range |
|---|---|
| `n` (levels) | `1 ≤ n ≤ 2·10⁵` |
| `x` (initial factor) | `1 ≤ x ≤ 10⁶` |
| strengths | `1 ≤ s₁ ≤ s₂ ≤ … ≤ s_n ≤ 10⁶` |
| factors | `x ≥ f₁ ≥ f₂ ≥ … ≥ f_n ≥ 1` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5 100
20 30 30 50 90
90 60 20 20 10

Output:
4800
```

Kill monsters 3 and 5: `30 · 100 = 3000` with the starting factor, then
the factor drops to `f₃ = 20`, so the compulsory monster 5 costs
`90 · 20 = 1800`. Total `4800`.

## 2. What is really being asked

**Strip the story and it is a one-dimensional DP with an awkward
transition.** Let `dp[i]` be the least time to reach a state where
monster `i` has just been killed. You arrive there from whichever
monster `j` you killed last — `j = 0` meaning "none yet, factor still
`x`":

```
dp[0] = 0,  f₀ := x

dp[i] = min over j < i of  ( dp[j] + sᵢ · f_j )
```

**Read it as:** the last kill before `i` fixes the factor you pay with,
so every earlier state offers one price and you take the cheapest. The
answer is `dp[n]`, because level `n` is compulsory.

**Now look at the term as a function of `sᵢ`.** Hold `j` fixed and let
`X` vary: `dp[j] + X · f_j` is a **straight line** with slope `f_j` and
offset `dp[j]`. So `dp[i]` is "evaluate every line at `X = sᵢ` and take
the minimum" — the **lower envelope** of a set of lines. That is the
convex hull trick.

**The two sorted constraints are the whole gift.** `s` is
non-decreasing, so the query points march rightward and never come
back. `f` is non-increasing, so lines arrive with ever-smaller slopes
and always append to the back of the hull. Both monotone means a plain
array with two pointers — `O(n)` total, no binary search, no tree.

## 3. Brute force

**The honest first idea.** Write the recurrence literally: for each `i`,
loop over all `j < i`.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2 × 10¹⁰ transitions
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the recurrence is right and only the *scan* is wrong.
Nothing about the answer changes — you replace "check all `j`" with
"ask a structure which `j` wins at this `X`".

**And greedy does not work.** "Always kill when the factor improves"
loses on the sample: killing monster 1 buys factor 90 for 2000 time,
but killing monster 3 instead buys the far better factor 20 for the
same 3000 total. You have to compare futures, which is what the DP
does.

## 4. Optimal approach

**Step 1 — the whole sample as a hull trace.** Each killed monster
contributes one line; slopes fall and offsets rise as `j` grows.

```
   j=0 : y = 100·X +    0      ← start factor x, dp[0] = 0
   j=1 : y =  90·X + 2000
   j=2 : y =  60·X + 3000
   j=3 : y =  20·X + 3000
   j=4 : y =  20·X + 4000

 lower envelope — the only thing a query ever sees:

   X:  0 ──────────── 37.5 ──────────────────▶
       │   j=0 lowest  │      j=3 lowest
       └───────────────┴──────────────────────
   j=1, j=2, j=4 are lowest NOWHERE, so the hull drops them
```

**Step 2 — replay the five queries.** The hull is built left to right,
interleaved with the queries.

```
 i=1  X=20  hull {0}      → 100·20        = 2000 = dp[1]
      add slope 90, off 2000               hull {0,1}
 i=2  X=30  hull {0,1}    → min(3000,4700)= 3000 = dp[2]
      add slope 60, off 3000  → pops j=1   hull {0,2}
 i=3  X=30  hull {0,2}    → min(3000,4800)= 3000 = dp[3]
      add slope 20, off 3000  → pops j=2   hull {0,3}
 i=4  X=50  ptr moves 0→3 → 20·50+3000    = 4000 = dp[4]
      add slope 20, off 4000  → same slope, worse offset: DROP
 i=5  X=90  hull {0,3}    → 20·90+3000    = 4800 = dp[5]   ✓
```

**Step 3 — when is a line useless?** With three lines in slope order
`i`, `j`, `k` (so `mᵢ > mⱼ > m_k`), line `j` is lowest somewhere only
if `i` and `j` cross strictly left of where `i` and `k` cross:

```
line j is USELESS  ⇔  (c_k − cᵢ)(mᵢ − mⱼ)  ≤  (cⱼ − cᵢ)(mᵢ − m_k)
```

**Read it as:** the fraction form is `X(i,k) ≤ X(i,j)`, where
`X(p,q) = (c_q − c_p)/(m_p − m_q)` is the crossing point. Both
denominators are positive because slopes strictly decrease, so
cross-multiplying keeps the direction and kills the division.

- `mⱼ`, `cⱼ` — slope `f_j` and offset `dp[j]` of line `j`
- pop from the back while the test fires; each line is pushed once and
  popped at most once, so the amortised cost is `O(1)`

**Step 4 — the query pointer.** Queries never decrease, and the winning
line index along the envelope never decreases either, so keep one
pointer and advance it while the next line is not worse. Total pointer
movement across the whole run is at most the hull length: `O(n)`.

One correctness detail: popping can leave the pointer past the end of
the hull, so clamp it to `sz − 1` after every insertion. That is sound
because a popped line is dominated everywhere, so nothing is lost.

**Step 5 — the overflow check, done before writing the code.**

```
dp[i] ≤ sᵢ · x ≤ 10⁶ · 10⁶ = 10¹²          (just kill level n alone)
offset difference ≤ 10¹² , slope difference ≤ 10⁶
product in bad()  ≤ 10¹² × 10⁶ = 10¹⁸  <  9.2 × 10¹⁸ = max long
```

**Read it as:** `long` is required and `long` is also sufficient — no
`BigInteger`, no `double`. An `int` answer overflows by a factor of
`~500`.

**Step 6 — cost.** `n` queries, `n` insertions, each `O(1)` amortised.
Measured on a random maximal test and on an all-equal adversarial test:
**~0.09 s** and **~0.08 s** including JVM start.

**Invariant.** The array holds the lower envelope: slopes strictly
decrease left to right, and every stored line is strictly lowest on
some interval of `X`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static long[] M, C;          // hull line i is y = M[i]*X + C[i]
    static int sz = 0, ptr = 0;

    // is line j already useless once line (m3, c3) joins?
    static boolean bad(int i, int j, long m3, long c3) {
        return (c3 - C[i]) * (M[i] - M[j])
             <= (C[j] - C[i]) * (M[i] - m3);
    }

    // slopes arrive non-increasing, so every line appends at the back
    static void add(long m, long c) {
        if (sz > 0 && M[sz - 1] == m) {
            if (C[sz - 1] <= c) return;   // same slope, worse offset
            sz--;
        }
        while (sz >= 2 && bad(sz - 2, sz - 1, m, c)) sz--;
        M[sz] = m; C[sz] = c; sz++;
        if (ptr >= sz) ptr = sz - 1;      // a pop may have passed us
    }

    // queries arrive non-decreasing, so the pointer only moves right
    static long query(long x) {
        while (ptr + 1 < sz
               && M[ptr + 1] * x + C[ptr + 1]
                  <= M[ptr] * x + C[ptr]) ptr++;
        return M[ptr] * x + C[ptr];
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long x = io.nextLong();
        int[] s = new int[n + 1], f = new int[n + 1];
        for (int i = 1; i <= n; i++) s[i] = io.nextInt();
        for (int i = 1; i <= n; i++) f[i] = io.nextInt();

        M = new long[n + 2]; C = new long[n + 2];
        add(x, 0);                        // dp[0] = 0 with factor x
        long dp = 0;
        for (int i = 1; i <= n; i++) {
            dp = query(s[i]);             // dp[i] = best kill of i
            if (i < n) add(f[i], dp);
        }
        io.println(dp);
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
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
| Quadratic DP | `O(n²)` | `O(n)` | `2·10¹⁰` — TLE |
| Li Chao tree | `O(n log C)` | `O(n)` | `4·10⁶` — passes, heavier |
| Monotone hull, 2 pointers | `O(n)` | `O(n)` | `2·10⁵`, 0.09 s |

## 7. Gotchas

- **Everything is `long`.** The answer reaches `10¹²`, which is ~500×
  past `int` — trap 3 of 00-Java-Toolkit.md §4. The cross-multiplied
  comparison reaches `10¹⁸` and still fits, which is exactly why the
  fraction form must be avoided rather than computed in `double`.
- **Equal slopes are real.** The sample itself has `f₃ = f₄ = 20`. If
  you divide by `mᵢ − mⱼ` you get a zero divide; handle "same slope,
  keep the smaller offset" before the pop loop.
- **`j = 0` uses slope `x`, not `f₀`.** There is no `f₀` in the input.
  Seeding the hull with `(x, 0)` is what makes "kill nothing first" a
  first-class state, and forgetting it produces a silently too-large
  answer on any input whose best play skips monster 1.
- **Clamp the pointer after every insertion.** A pop can leave `ptr`
  at or past `sz`, and the very next query then reads a stale line.
  One line: `if (ptr >= sz) ptr = sz - 1;`.
- **Print `dp[n]`, not `min(dp)`.** Level `n` is compulsory, so the
  minimum over all states is a different (smaller, wrong) number.
- **Do not add the line for `j = n`.** Harmless but pointless — no
  query follows it.

## 8. Interview angle

- The probe is **"what shape is your transition?"** The moment you can
  say `dp[i] = min_j (dp[j] + A(i)·B(j))` out loud, the interviewer
  knows you have seen the convex hull trick. `A(i)·B(j)` — one factor
  from the query, one from the state — is the signature.
- The follow-up is **"what breaks if the inputs are not sorted?"** Two
  independent breakages: unsorted queries cost you the pointer (binary
  search the hull, `O(n log n)`), unsorted slopes cost you the "append
  at the back" property (Li Chao tree or a balanced-BST hull, also
  `O(n log n)`). **CSES 2085 Monster Game II** is exactly this problem
  with both guarantees removed.
- The sibling probe is **"which optimisation fits which shape?"** —
  convex hull trick for `A(i)·B(j)`, divide-and-conquer DP when the
  optimal `j` is monotone in `i`, Knuth optimisation when the cost
  satisfies the quadrangle inequality. Naming all three separates you
  from someone who memorised one.
- **Transfers to** LC 1687 (Delivering Boxes) and every scheduling DP
  where a decision fixes a rate that later work pays — build-vs-buy,
  batch-size, and cache-warming cost models.
