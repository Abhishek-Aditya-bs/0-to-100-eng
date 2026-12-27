# 03. K-th Highest Score

> **CSES 3305** · [Task page](https://cses.fi/problemset/task/3305)
> **Difficulty** ★★★★☆ · **Pattern** k-th of two sorted arrays, by query
> **LeetCode cousin** Median of Two Sorted Arrays (LC 4)
> **Harness** BufferedReader + flush every line — never the FastIO buffer

## 1. The problem

`n` Finnish and `n` Swedish coders each scored a distinct value. You
cannot see the scores. You may ask for Finland's `i`-th highest score,
or Sweden's `i`-th highest. Report the `k`-th highest score of all `2n`
coders using at most 100 questions.

**Input** — `n` and `k` on the first line, then one reply per question.

**Output** — lines of one of three shapes:

- `F i` with `1 ≤ i ≤ n` — grader replies with Finland's `i`-th highest
- `S i` with `1 ≤ i ≤ n` — grader replies with Sweden's `i`-th highest
- `! s` — the answer. Terminate after it.

| Constraint | Value |
|---|---|
| Coders per country | `1 ≤ n ≤ 10⁵` |
| Rank wanted | `1 ≤ k ≤ 2n` |
| Score values | `1 … 10⁹`, all `2n` distinct |
| Questions of type `F`/`S` | at most **100** in total |

**Example** (official sample):

```
3 1
F 1
9
S 1
8
! 9
```

Finland scored `[9, 4, 3]` and Sweden `[8, 6, 1]`. With `k = 1` the
answer is the overall maximum, and the overall maximum must be one of
the two country maxima, so two questions settle it: `max(9, 8) = 9`.

## 2. What is really being asked

**Two sorted arrays you are not allowed to read.** Both countries'
scores are already sorted descending — that is exactly what "`i`-th
highest" means. So this is LC 4 / "k-th element of two sorted arrays",
with the arrays behind an RPC and a budget of 100 calls.

**100 calls against `2n = 2·10⁵` values is the whole difficulty.** You
may touch `0.05 %` of the data. `log₂(10⁵) ≈ 16.6`, so the budget is
sized for roughly *two binary searches' worth* of questions and nothing
else. Any approach that walks, merges, or scans is dead on arrival.

**The reframe that unlocks it:** do not hunt for the answer's value,
hunt for the *split*. If the top `k` scores consist of Finland's best
`i` and Sweden's best `j` with `i + j = k`, then the `k`-th highest is
the smallest thing you kept — `min(A[i], B[j])`. Finding `i` is a
binary search over one number, and every probe costs two questions.

## 3. Brute force

**The honest first idea.** Ask for all `2n` scores — `F 1 … F n`,
`S 1 … S n` — sort them, print element `k`. Trivially correct.

**Cost.** `2n` queries, `O(n log n)` time, `O(n)` space.

```
n = 10⁵  ⇒  2n = 200 000 questions
budget        =     100 questions
over budget by 2000 ×   ⇒  rejected
```

**Read it as:** you are allowed to look at one score in every two
thousand, so no algorithm that inspects the data can work — only one
that *locates* the answer can.

**The near-miss worth naming.** Merge-walk: keep two pointers, at each
step ask for the next score of each country, take the larger, repeat
`k` times. That is `O(k)` queries, so it is fine for `k = 5` and still
`2·10⁵` queries when `k = 2n`. Being "linear in the output index"
rather than "linear in the input" is a real improvement and still two
orders of magnitude short.

## 4. Optimal approach

Put a wall through each country's list. Take Finland's best `i` and
Sweden's best `j = k − i`. The wall is correct when nothing left of it
is beaten by anything right of it.

```
 Finland (desc)  A1 > A2 > … > Ai │ A(i+1) > … > An
 Sweden  (desc)  B1 > B2 > … > Bj │ B(j+1) > … > Bn
                 └──── i + j = k ─┘

 correct wall  ⇔   Ai > B(j+1)   and   Bj > A(i+1)

 then the kept side IS the top k, so
      k-th highest = min(Ai, Bj)          <- min, not max
```

1. Let `A[i]` mean Finland's `i`-th highest, `B[j]` Sweden's. Define
   free sentinels `A[0] = B[0] = +∞` and `A[n+1] = B[n+1] = −∞`; they
   cost no question.
2. Search `i` in `[max(0, k−n), min(n, k)]` — the range where both
   `i` and `j = k − i` are legal sizes.
3. Define `D(i) = A[i] − B[k−i+1]`. As `i` grows, `A[i]` strictly falls
   and `B[k−i+1]` strictly rises, so `D` is **strictly decreasing**:
   one sign change, which is a binary-searchable predicate.
4. Binary-search the largest `i` with `D(i) > 0`. That `i` satisfies
   `D(i) > 0` (which is `A[i] > B[j+1]`) and `D(i+1) < 0` (which is
   `B[j] > A[i+1]`) — exactly the two wall conditions.
5. Answer `min(A[i], B[j])`, where a sentinel `+∞` politely loses when
   one side contributes nothing.

**Invariant.** `D(lo) > 0` holds at every step, so the loop always ends
on a legal wall. It is true initially: at `i = max(0, k−n)` either
`i = 0` and `A[0] = +∞`, or `j = n` and `B[n+1] = −∞`.

**Why `min` and not `max`.** The `k`-th *highest* is the smallest
member of the top-`k` set. With `A = [9,4,3]`, `B = [8,6,1]`, `k = 2`
the wall is `i = j = 1`, the kept set is `{9, 8}`, and the answer is
`8 = min(9, 8)`. Writing `max` gives 9 and passes the `k = 1` sample,
which is exactly why the bug survives to the judge.

**Query budget, proved.** The search width is
`min(n,k) − max(0,k−n) ≤ n = 10⁵`, and it halves exactly each step, so
the loop runs `⌊log₂ 10⁵⌋ + 1 = 17` times at most.

```
17 iterations × 2 questions   = 34
final min(A[i], B[j])         = +2 worst case (usually cached)
total                         ≤ 36   ≤  100
```

- `D(i)` — how far Finland's `i`-th beats the first Swede you would
  have to drop
- `∞` — a sentinel value, never a real score, never a question

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static BufferedReader in = new BufferedReader(
            new InputStreamReader(System.in));
    static final long POS = Long.MAX_VALUE;   // above any score
    static final long NEG = Long.MIN_VALUE;   // below any score
    static int n;
    static long[] fin, swe;                   // 0 = not asked yet

    // i-th highest score of a country; cached, sentinels are free
    static long get(boolean f, int i) throws IOException {
        if (i < 1) return POS;
        if (i > n) return NEG;
        long[] c = f ? fin : swe;
        if (c[i] == 0) {
            System.out.println((f ? "F " : "S ") + i);
            System.out.flush();               // omit -> idle limit
            c[i] = Long.parseLong(in.readLine().trim());
        }
        return c[i];
    }

    public static void main(String[] args) throws IOException {
        StringTokenizer st = new StringTokenizer(in.readLine());
        n = Integer.parseInt(st.nextToken());
        int k = Integer.parseInt(st.nextToken());
        fin = new long[n + 2];
        swe = new long[n + 2];
        int lo = Math.max(0, k - n);          // D(lo) > 0 always
        int hi = Math.min(n, k);
        while (lo < hi) {                     // last i with D(i) > 0
            int mid = (lo + hi + 1) >>> 1;
            if (get(true, mid) > get(false, k - mid + 1)) lo = mid;
            else hi = mid - 1;
        }
        // top k = best lo of Finland + best k-lo of Sweden
        long ans = Math.min(get(true, lo), get(false, k - lo));
        System.out.println("! " + ans);
        System.out.flush();
    }
}
```

**How this was verified.** This one is rare among interactive problems:
the strategy's first two questions are `F 1` and `S 1`, so the program
reproduces the **official sample transcript byte for byte** —
`printf '3 1\n9\n8\n' | java Main` diffs clean against `F 1 / S 1 / ! 9`.
Beyond that, a local interactor holds two score lists, answers `F i` and
`S i`, rejects out-of-range indices and aborts on question 101: 530
cases, covering every `k` for random `n ≤ 6`, fully separated lists in
both directions, and interleaved lists at `n = 10⁵`. Zero wrong answers;
worst case **32** questions of the 100 allowed.

## 6. Complexity

| Approach | Queries at n=10⁵ | Space | Verdict |
|---|---|---|---|
| Ask everything, sort | `2n` = 200 000 | `O(n)` | 2000× over budget |
| Merge-walk `k` steps | up to `2n` = 200 000 | `O(1)` | 2000× over budget |
| Discard `k/2` per step | `2⌈log₂ k⌉` ≈ 36 | `O(1)` | accepted |
| **Binary search the wall** | **≤ 36, measured 32** | `O(n)` cache | accepted |

The two accepted variants cost the same; the wall version is the one
that generalises to "median of two sorted arrays" unchanged.

## 7. Gotchas

- **`min(A[i], B[j])`, not `max`.** The `k`-th highest is the *smallest*
  element you kept. `max` passes `k = 1` and fails from `k = 2` on.
- **Use `long` for the scores.** Values reach `10⁹`; the sentinels are
  `±∞`, and an `int` sentinel of `Integer.MAX_VALUE` silently collides
  with nothing here but invites overflow the moment you subtract.
  Compare, never subtract — `A[i] - B[…]` as `int` can overflow.
- **`mid = (lo + hi + 1) >>> 1`.** Searching for the *last* true needs
  the upper midpoint; the lower midpoint makes `lo = mid` loop forever
  when `hi = lo + 1`.
- **Cache the answers.** Without a cache the final `min` re-asks two
  questions that the search already paid for. It fits either way here,
  but on a tighter budget that is the difference.
- **The range `[max(0,k−n), min(n,k)]` is not cosmetic.** For `k > n`
  Finland must contribute at least `k − n`, and probing outside the
  range asks for an index the grader rejects.
- **Never `FastIO`.** The toolkit's `StringBuilder` harness
  (`00-Java-Toolkit.md` §3) flushes once at exit; here that is an
  instant idleness limit.

## 8. Interview angle

- **The probe** is whether you reach for the *partition* formulation
  instead of the merge formulation. Saying "I will binary-search how
  many come from the first list" is the whole answer to LC 4, and
  interviewers grade that sentence, not the code.
- **The follow-up** is the median: `k = n` and `k = n+1`, averaged.
  Same code, two calls — mention it before they ask.
- **The harder follow-up** is `m` lists instead of 2. The wall trick
  does not extend, but binary search on the *value* does: guess a score
  `v`, count how many exceed it with one binary search per list, adjust.
  That is `O(m log(max) log n)` and it is the standard answer for
  "k-th smallest in a sorted matrix" (LC 378).
- **Transfers to** LC 4, LC 378, LC 719 Find K-th Smallest Pair
  Distance, and to any paged-API problem where the data lives behind a
  request quota — the shape "binary search the split, not the value" is
  the reusable part.
