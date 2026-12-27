# 19. Maximum Average Subarrays

> **CSES 3301** · [Task page](https://cses.fi/problemset/task/3301)
> **Difficulty** ★★★★☆ · **Pattern** Merging monotonic stack of averages
> **LeetCode cousin** Maximum Average Subarray II (644) — distant
> **Harness** FastIO required

---

## 1. The problem

You are given `n` positive integers. For **every** position `i`, look
at all subarrays that **end** at `i` and find the one with the largest
average. If several subarrays tie on average, take the **longest** of
them. Print the length of that winner, for every `i`.

**Input** — line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output** — `n` integers: for each `i`, the length of the best
subarray ending at `i`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                 Output
7                     1 1 2 1 4 1 2
1 6 4 6 2 5 5
```

Take `i = 5`. The five subarrays ending there have averages
`3.8, 4.5, 4, 4, 2` for lengths `5, 4, 3, 2, 1`. The best is `4.5`,
achieved by `6 4 6 2` — length `4`. At `i = 7` the averages tie at `5`
for lengths `1` and `2`, so the longer one wins and the answer is `2`.

---

## 2. What is really being asked

**Classification first.** This is not a DP, not a sliding window, and
not a binary search. It is a **monotonic stack** — the family that owns
*Nearest Smaller Values* and *Advertisement* in
[02 — Sorting and Searching](../02-Sorting-and-Searching/) — with one
mutation: instead of popping elements and throwing them away, this
stack **merges** them into blocks. That merge-on-pop variant is the
Pool Adjacent Violators idea, and it shows up again in the amortised
work of [11 — Sliding Window Problems](../11-Sliding-Window-Problems/).

**Strip the story and one fact does everything.** Averages obey the
**mediant inequality**: glue a group with average `p` to a group with
average `q` and the combined average lands strictly between `p` and
`q` (equal to both only when `p = q`). Nothing else about the numbers
matters.

**So the greedy writes itself.** You are standing at `i` and deciding
how far left to reach. Reaching further left only helps if the stuff
you are absorbing has a **higher** average than what you already hold —
that is the mediant pulling you up. It hurts if the absorbed chunk is
lower. The only question left is what "the stuff to the left" means,
and the answer is: whole blocks that earlier steps already fused.

**The tie rule is not a footnote.** "Longest among ties" is precisely
what turns the comparison from `>` into `≥` in one line of code. Absorb
a chunk of *equal* average and the average does not move, but the
length grows — exactly what the statement asks for.

---

## 3. Brute force

**The honest first idea.** For each `i`, walk `l` from `i` down to `1`,
keep a running sum, and compare `sum/len` against the best so far using
cross-multiplication so no floating point is involved.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ (i, l) pairs
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the pair count alone sinks you even at one operation
per pair, so the answer cannot enumerate starting positions.

**The clever-looking approach that also fails.** "Average ≥ λ" is a
classic binary-search target: a subarray `[l..i]` has average `≥ λ`
exactly when

```
 (x_l − λ) + (x_{l+1} − λ) + … + (x_i − λ)  ≥  0
```

**Read it as:** subtract `λ` from every element, and the average test
becomes a plain sum test.

- `λ` (lambda) — the candidate average being tested

So for one fixed `i` you could binary search `λ` and check the shifted
prefix minimum. But that is `O(n log(1/ε))` **per index**, `n` indices,
and worse, `λ` changes with `i`, so nothing is reusable. It also
answers "is there a subarray" rather than "which is longest among
ties", which the required tie-break makes painful in floating point.
This is the trap the problem is built around.

---

## 4. Optimal approach

Keep a stack of **blocks**, each storing `(sum, count)`. Write a block
as `[sum|count]`. Process the sample left to right:

```
  x :   1     6     4     6     2     5     5
  i :   1     2     3     4     5     6     7

 i=1  push (1|1)              stack [1|1]              ans 1
 i=2  6 vs top avg 1 → no     stack [1|1][6|1]         ans 1
 i=3  4 vs top avg 6 → MERGE  (4|1)+(6|1) = (10|2)
      avg 5 vs next avg 1 → stop
                              stack [1|1][10|2]        ans 2
 i=4  6 vs top avg 5 → no     stack [1|1][10|2][6|1]   ans 1
 i=5  2 vs top avg 6 → MERGE  → (8|2)  avg 4
      4 vs next avg 5 → MERGE → (18|4) avg 4.5
      4.5 vs avg 1 → stop     stack [1|1][18|4]        ans 4
 i=6  5 vs top avg 4.5 → no   stack [1|1][18|4][5|1]   ans 1
 i=7  5 vs top avg 5 → MERGE  (tie, so absorb) → (10|2)
      5 vs avg 4.5 → stop     stack [1|1][18|4][10|2]  ans 2
```

Read the `ans` column: `1 1 2 1 4 1 2`. That is the official output,
and the whole run touched each element a constant number of times.

**The algorithm in four steps.**

1. Arrive at `xᵢ`. Start a fresh block `cur = (xᵢ, 1)`.
2. While the stack is non-empty and `avg(top) ≥ avg(cur)`, pop the top
   and fuse it into `cur` — sums add, counts add.
3. Push `cur`. Its `count` is the answer for `i`.
4. Never look inside a block again.

**Why the top block is the answer.** Two claims, both from the mediant.

*Claim A — a block never needs to be split.* Every proper suffix of a
block has average `≤` the block's average. True for a singleton, and
preserved by a merge `A ⊕ B` with `avg(A) ≥ avg(B)`: a suffix living
inside `B` has average `≤ avg(B) ≤ avg(A ⊕ B)`; a suffix `A' ⊕ B` that
cuts into `A` loses the high-average front slice `A''` of `A`, and
since `avg(A') ≤ avg(A)` the mediant forces `avg(A'') ≥ avg(A)`, so
dropping `A''` can only lower the result.

*Claim B — reaching past the top block never helps.* After the loop
stops, `avg(block below) < avg(top)` strictly. By induction the block
below is itself the best suffix of the prefix that ends where it ends,
so **any** chunk to the left of the top block has average
`≤ avg(below) < avg(top)`. Gluing it on pulls the average strictly
down, by the mediant.

Together: the best suffix is a whole number of blocks, and adding any
block strictly hurts — so it is exactly the top block.

**Invariant.** Bottom to top the stack averages are **strictly
increasing**, and each block is the longest maximum-average suffix of
the prefix that ends at its right edge.

**Comparing averages without doubles.** `avg(top) ≥ avg(cur)` is

```
 sumTop / cntTop  ≥  sumCur / cntCur
    ⇔  sumTop · cntCur  ≥  sumCur · cntTop
```

**Read it as:** both counts are positive, so cross-multiplying is safe
and keeps the whole algorithm in exact integer arithmetic.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] sum = new long[n];   // stack of block sums
        int[] cnt = new int[n];     // stack of block lengths
        int top = 0;
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < n; i++) {
            long s = io.nextInt();
            int c = 1;
            // absorb left blocks whose average is >= ours
            while (top > 0
                   && sum[top - 1] * c >= s * cnt[top - 1]) {
                top--;
                s += sum[top];
                c += cnt[top];
            }
            sum[top] = s;
            cnt[top] = c;
            top++;
            sb.append(c).append(i + 1 == n ? '\n' : ' ');
        }
        System.out.print(sb);
    }

    // ------ input half of 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

The two parallel arrays *are* the stack — `sum[top-1]` and
`cnt[top-1]` are the top block. Popping is `top--`, and the popped
slot is immediately overwritten by the fused block, so no clearing is
needed.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All (i, l) pairs | `O(n²)` | `O(1)` | ~200 s, TLE |
| Binary search λ per i | `O(n² log)` | `O(n)` | far worse, TLE |
| Merging stack | `O(n)` | `O(n)` | ~25 ms, AC |

The `while` loop looks dangerous but is `O(n)` **amortised**: every
index joins a block once and every merge destroys one block, so there
are at most `n − 1` merges across the entire run.

---

## 7. Gotchas

- **Sums must be `long`.** `2·10⁵ × 10⁶ = 2·10¹¹`, already `100×` past
  `int`. Worse, the comparison multiplies a sum by a count:
  `2·10¹¹ × 2·10⁵ = 4·10¹⁶`, which still fits a `long` (`9.2·10¹⁸`)
  but would be meaningless in `int`. Trap 3 in 00-Java-Toolkit.md.
- **The comparison is `≥`, not `>`.** With `>` you stop at an equal
  average and print the *shortest* tie instead of the longest. The
  sample's `i = 7` is exactly this test: `≥` prints `2`, `>` prints
  `1`. Nothing else in the sample distinguishes them.
- **Never use `double` for the average.** `18/4` versus `5/1` is fine,
  but sums up to `2·10¹¹` divided by counts up to `2·10⁵` produce
  values whose ties `double` cannot resolve reliably — and ties are
  the whole tie-break rule.
- **The answer is the count of the block you just pushed**, not the
  stack depth and not the total merged so far. Print `c` immediately
  after the merge loop.
- **`n` answers on one line.** Build one `StringBuilder`; `println`
  per index is trap 2 and costs more than the algorithm.
- **`n = 1`** must print `1`: the merge loop never runs.

---

## 8. Interview angle

- The interviewer is testing whether you reach for the **mediant**
  instead of for machinery. Say it out loud early: "prepending a
  higher-average chunk raises the average, so I greedily extend left
  while the chunk to the left is at least as good." The stack is then
  just bookkeeping for "the chunk to the left".
- **Expected follow-up:** "prove a block never has to be split." That
  is Claim A above, and it is the only part of this problem where a
  candidate usually hand-waves. Rehearse it.
- **Second follow-up:** "now find the single best-average subarray of
  length at least `L`." Different problem — that one *is* the binary
  search on `λ` plus a prefix minimum with a lag of `L`, i.e. LeetCode
  644. Knowing when each tool applies is the actual signal.
- **Transfers to:** LeetCode 84, 85, 907, 2289 — every "pop and fuse"
  stack. Once you have seen merging blocks, isotonic regression and
  the CPU-scheduling "pool adjacent violators" problems read the same.
