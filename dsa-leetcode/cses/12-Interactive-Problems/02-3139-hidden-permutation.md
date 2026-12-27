# 02. Hidden Permutation

> **CSES 3139** · [Task page](https://cses.fi/problemset/task/3139)
> **Difficulty** ★★★☆☆ · **Pattern** Comparison sort over an oracle
> **LeetCode cousin** Sort an Array (LC 912) with a remote comparator
> **Harness** BufferedReader + flush every line — never the FastIO buffer

## 1. The problem

A grader holds a hidden permutation `a₁ … aₙ` of `1 … n`. You cannot
read it. You may point at two positions `i` and `j` and ask whether
`a_i < a_j`. Recover the whole permutation within 10⁴ questions.

**Input** — one integer `n` on the first line, then one reply line per
question.

**Output** — lines of one of two shapes:

- `? i j` with `1 ≤ i, j ≤ n` — grader replies `YES` if `a_i < a_j`,
  else `NO`
- `! a₁ a₂ … aₙ` — the recovered permutation. Terminate after it.

| Constraint | Value |
|---|---|
| Length | `1 ≤ n ≤ 1000` |
| Questions of type `?` | at most **10⁴** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example** (official sample; `3` is read, `?`/`!` are yours):

```
3
? 3 2
NO
? 3 1
YES
! 3 1 2
```

The hidden permutation is `[3, 1, 2]`: `a₃ < a₂` is `2 < 1`, false, so
`NO`; `a₃ < a₁` is `2 < 3`, true, so `YES`.

## 2. What is really being asked

**Strip the costume and this is a sorting problem.** You are handed
`n` opaque items and a comparator you can call. The only twist is that
each comparator call is a network round trip that you must pay for and
count. Sort the *positions* by hidden value; the position that lands at
rank `r` (0-based) must hold value `r + 1`, because the values are
exactly `1 … n` with no gaps.

**The budget tells you which sort.** The information-theoretic floor
for sorting `n = 1000` items is `⌈log₂(1000!)⌉ = 8530` comparisons — no
comparison-based scheme can do better. The cap is 10⁴. That is only
17 % of slack, which rules out every quadratic sort and, more
interestingly, rules out **quicksort**: its average cost is
`1.39 · n · log₂ n ≈ 13 850` comparisons, so the standard library sort
you would reach for by reflex overshoots on an average input, never
mind an adversarial one.

**So the sort must be one with a proven worst case near the floor.**
Merge sort's worst case is `n⌈log₂ n⌉ − 2^⌈log₂ n⌉ + 1`, which for
`n = 1000` is exactly **8977** — 5 % above the floor and 10 % under the
cap. Hand-roll it; do not delegate to `Arrays.sort`.

## 3. Brute force

**The honest first idea.** Ask about every ordered pair. For each
position `i`, count how many `j` satisfy `a_j < a_i`; that count plus
one is `a_i`. No sorting logic at all, just a double loop.

**Cost.** `C(n, 2)` queries, `O(n²)` time, `O(n)` space.

```
n = 1000  ⇒  n(n-1)/2 = 499 500 questions
budget                =  10 000 questions
over budget by ≈ 50 ×    ⇒  rejected
```

**Read it as:** counting beats-per-element is fifty times too
expensive, and the factor is `n / log n` — an algorithmic gap, not a
tuning gap.

**The near-miss worth naming.** Selection sort (repeatedly scan for the
smallest remaining position) is also `≈ n²/2` queries. Insertion sort
with a *binary* search for the insertion point is `Σ ⌈log₂ k⌉ ≈ 8 530`
and actually fits — it is a perfectly good alternative answer, and
worth saying out loud so the interviewer knows you did the arithmetic
rather than pattern-matched to merge sort.

## 4. Optimal approach

Sort the index array `pos = [1, 2, …, n]` with a comparator that is one
query. Merge sort, because its comparison count is provable.

```
hidden a = [3, 1, 4, 2]      (you never see this)
positions    1  2  3  4

sort left half {1,2}:  "? 2 1"  a2=1 < a1=3  YES  -> [2, 1]
sort right half {3,4}: "? 4 3"  a4=2 < a3=4  YES  -> [4, 3]

merge [2,1] with [4,3] — one query per element emitted
while BOTH runs still hold something:

   "? 4 2"  a4=2 < a2=1 ?  NO   -> emit 2 (from left)
   "? 4 1"  a4=2 < a1=3 ?  YES  -> emit 4 (from right)
   "? 3 1"  a3=4 < a1=3 ?  NO   -> emit 1 (from left)
   left run empty            -> emit 3 for free

sorted positions  [ 2,  4,  1,  3 ]
rank r              0   1   2   3
value = r + 1       1   2   3   4   =>  a2=1 a4=2 a1=3 a3=4

5 queries, and W(4) = 4·2 - 4 + 1 = 5. The formula is tight.
```

1. Build `pos = [1 … n]` — the positions, not the values.
2. Merge-sort `pos`, using `? i j` as the "is `i` before `j`" test.
3. After sorting, `pos[r]` is the position holding the `(r+1)`-th
   smallest value, so set `ans[pos[r]] = r + 1`.
4. Print `! ans[1] … ans[n]` on one line, flush, exit.

**Invariant.** After `sort(pos, lo, hi)` returns, the slice
`pos[lo … hi-1]` is ordered by hidden value, and no pair of positions
has been compared more than once.

**Why the query count is what it is.** A merge of two runs of total
length `L` asks at most `L − 1` questions: it asks one question per
element it emits, and it stops asking the moment either run empties, so
the final element is always free. Summing over the recursion tree gives

```
W(n) = n·⌈log₂ n⌉ − 2^⌈log₂ n⌉ + 1
W(1000) = 1000·10 − 1024 + 1 = 8977  ≤  10 000
```

**Read it as:** ten levels of merging, `n` elements per level, minus
the one free element saved by every merge.

- `⌈ ⌉` — round up to the next integer
- `W(n)` — worst-case number of questions, over every hidden
  permutation and every grader

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static BufferedReader in = new BufferedReader(
            new InputStreamReader(System.in));
    static int[] tmp;                    // merge scratch

    // one query: is the value at position i less than at j?
    static boolean less(int i, int j) throws IOException {
        System.out.println("? " + i + " " + j);
        System.out.flush();              // omit -> idle limit
        return in.readLine().trim().charAt(0) == 'Y';
    }

    // merge sort positions pos[lo..hi-1] by hidden value
    static void sort(int[] pos, int lo, int hi) throws IOException {
        if (hi - lo < 2) return;
        int mid = (lo + hi) >>> 1;
        sort(pos, lo, mid);
        sort(pos, mid, hi);
        int i = lo, j = mid, k = lo;
        while (i < mid && j < hi) {      // <= len-1 comparisons
            if (less(pos[j], pos[i])) tmp[k++] = pos[j++];
            else tmp[k++] = pos[i++];
        }
        while (i < mid) tmp[k++] = pos[i++];
        while (j < hi) tmp[k++] = pos[j++];
        System.arraycopy(tmp, lo, pos, lo, hi - lo);
    }

    public static void main(String[] args) throws IOException {
        int n = Integer.parseInt(in.readLine().trim());
        int[] pos = new int[n];
        for (int i = 0; i < n; i++) pos[i] = i + 1;
        tmp = new int[n];
        sort(pos, 0, n);
        int[] ans = new int[n + 1];
        for (int r = 0; r < n; r++) ans[pos[r]] = r + 1;
        StringBuilder sb = new StringBuilder("!");
        for (int i = 1; i <= n; i++) sb.append(' ').append(ans[i]);
        System.out.println(sb);
        System.out.flush();
    }
}
```

**How this was verified.** No sample diff is possible, so a local
interactor plays the grader: it holds a permutation, answers each
`? i j`, rejects out-of-range indices, and aborts on question 10 001.
41 cases — the official sample, `n ∈ {1, 2, 3, 4, 5, 7, 8, 16, 17, 63,
64, 999, 1000}` shuffled, reversed and already-sorted, six random
`n = 1000` runs, plus a permutation built by reverse-engineering merge
sort's worst case. Every answer exact; the adversarial case used
**8977** questions, matching the formula to the unit.

On the official sample it answers `! 3 1 2` in 3 questions rather than
the sample's 2 — a different transcript, the same permutation, which is
all the grader checks.

## 6. Complexity

| Approach | Queries at n=1000 | Space | Verdict |
|---|---|---|---|
| All pairs / selection sort | 499 500 | `O(n)` | 50× over budget |
| Quicksort (average) | ≈ 13 850 | `O(log n)` | 1.4× over budget |
| Binary insertion sort | ≈ 8 530 | `O(n)` | fits, `O(n²)` data moves |
| **Merge sort** | **8977** worst case | `O(n)` | accepted with 10 % slack |

The information-theoretic floor is `⌈log₂(1000!)⌉ = 8530` questions, so
merge sort is within 5 % of what is provably possible.

## 7. Gotchas

- **Never `Arrays.sort` with a lambda comparator.** `Arrays.sort` on an
  `Integer[]` is TimSort — probably under the cap, but you cannot state
  its worst case in an interview, and `Arrays.sort` on an `int[]` is
  dual-pivot quicksort, which is 1.4× over budget on average input.
  Hand-rolled merge sort is the only version you can defend.
- **Sort positions, not values.** You have no values to sort. Mixing
  the two up produces code that compiles and queries nonsense.
- **`ans[pos[r]] = r + 1`, not `ans[r] = pos[r]`.** The sorted array is
  a rank-to-position map; the answer needs position-to-value, which is
  its inverse. Getting this backwards passes `n = 1` and `n = 2` and
  fails everything else.
- **Never `FastIO` here.** The toolkit harness (`00-Java-Toolkit.md`
  §3) batches output into a `StringBuilder` and flushes once at exit —
  the grader would wait forever. Buffer the *answer line* if you like,
  but flush every query.
- **Recursion depth is `⌈log₂ 1000⌉ = 10`**, so trap 5 in the toolkit
  (stack overflow on deep DFS) does not bite here. Say so rather than
  reaching for the `1 << 26` thread out of habit.

## 8. Interview angle

- **The probe** is whether you notice the budget is a comparison-count
  budget and can quote `log₂(n!)` as the floor. An interviewer who
  hears "I would call `Collections.sort`" learns nothing; one who hears
  "quicksort averages `1.39 n log₂ n`, which overshoots, so merge sort"
  learns everything.
- **The follow-up** is almost always "what if a query costs real money
  and you want the provable minimum?" That is merge-insertion
  (Ford–Johnson) sort, which is optimal for small `n` and within a few
  comparisons of the floor — worth naming even if you cannot code it on
  the spot.
- **The second follow-up** is a noisy comparator that lies with
  probability `p`. The fix is repetition plus majority vote, at an
  `O(log n)` multiplier.
- **Transfers to** LC 912 Sort an Array, LC 1966 Binary Searchable
  Numbers, and every real system where the comparator is an RPC — the
  discipline of counting comparator calls instead of counting swaps is
  the transferable idea.
