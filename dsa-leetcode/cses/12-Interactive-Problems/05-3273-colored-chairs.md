# 05. Colored Chairs

> **CSES 3273** · [Task page](https://cses.fi/problemset/task/3273)
> **Difficulty** ★★★★☆ · **Pattern** Parity break on an odd cycle
> **LeetCode cousin** Find Peak Element (LC 162) — same discrete-IVT trick
> **Harness** BufferedReader + flush every line — never the FastIO buffer

## 1. The problem

`n` chairs sit in a circle, each red or blue, with `n` **odd**. Chairs
`i` and `i+1` are neighbours and chair `n+1` means chair 1. You cannot
see the colors; you may ask for one chair's color at a time. Find a
neighbouring pair that share a color, in at most 20 questions.

**Input** — `n` on the first line, then one reply per question.

**Output** — lines of one of two shapes:

- `? i` with `1 ≤ i ≤ n` — grader replies `R` or `B`
- `! i` — claim chairs `i` and `i+1` match. Terminate after it.

| Constraint | Value |
|---|---|
| Chairs | `3 ≤ n ≤ 2·10⁵`, **`n` is odd** |
| Questions of type `?` | at most **20** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example** (official sample):

```
5
? 1
R
? 2
B
? 3
B
! 2
```

Chairs 2 and 3 both came back `B`, so the pair `(2, 3)` answers it.

## 2. What is really being asked

**"`n` is odd" is not flavour text — it is the existence proof.** A
circle with no monochromatic neighbouring pair is a proper 2-coloring
of a cycle, and a cycle is 2-colorable exactly when its length is even.
So for odd `n` the answer always exists, and it exists *because* colors
cannot alternate all the way round without contradicting themselves at
the seam.

**That converts the search into a boundary hunt.** Walk from chair 1
and ask, at each chair, "is the color still what perfect alternation
predicts?" The answer is yes at chair 1 by definition. It must be no by
the time you come back to chair 1, because `n` is odd. A predicate that
is true at one end and false at the other has a flip somewhere, and the
flip *is* the monochromatic pair.

**20 questions against `2·10⁵` chairs** says binary search, loudly:
`⌈log₂(2·10⁵)⌉ = 18`, plus one to learn chair 1's color, is 19. The
budget of 20 leaves room for exactly one wasted question — which is
precisely the question a careless solution wastes on chair `n`.

## 3. Brute force

**The honest first idea.** Ask `? 1`, `? 2`, `? 3`, … and stop the
moment two consecutive replies agree. If you get all the way round with
no match, chair `n` and chair 1 must agree.

**Cost.** Up to `n` queries, `O(1)` space.

```
n = 2·10⁵  ⇒  200 000 questions worst case
budget          =      20 questions
over budget by 10⁴ ×   ⇒  rejected
```

**Read it as:** the scan is right and hopeless — the break can sit
anywhere, so the adversary puts it last, and you pay `n`.

**The near-miss worth naming.** Random sampling: probe random chairs
and their neighbours hoping to land on a break. With a single break in
`2·10⁵` chairs, 10 random probes find it with probability `≈ 10⁻⁴`.
Randomisation is the right instinct on many interactive problems and
exactly the wrong one here, because the answer can be unique.

## 4. Optimal approach

Define a boolean that is forced true at one end and forced false at the
other, then binary-search its flip.

```
 Ask chair 1 once. Call its color c.
 "Alternation" predicts:  odd chair -> c,  even chair -> not c.

 g(i) = 1 if chair i's real color equals that prediction, else 0.

 chairs   1    2    3    4    5    6    7   | 8 == 1
 predict  c   !c    c   !c    c   !c    c   |  !c
 actual   c   !c    c    c   !c    c   !c   |   c     (break at 3)
 g(i)     1    1    1    0    0    0    0   |   0
                     └─ flip here ──┘
          g(3)=1 and g(4)=0  =>  chairs 3 and 4 share a color

 g(1) = 1 always  (chair 1 equals its own prediction)
 g(n+1) = 0 FREE  (chair n+1 IS chair 1, color c; n+1 is even
                   because n is odd, so the prediction is !c)
```

1. Query chair 1 once; remember its color `c`.
2. Set `lo = 1` and `hi = n + 1`. Invariant: `g(lo) = 1`, `g(hi) = 0`.
3. While `hi − lo > 1`: let `mid = (lo + hi) / 2`, query chair `mid`,
   compute `g(mid)`. If `1`, set `lo = mid`; else set `hi = mid`.
4. Finish with `hi = lo + 1` and print `! lo`.

**Invariant.** `g(lo) = 1` and `g(hi) = 0` at every step, and `hi − lo`
strictly shrinks — so the loop ends on an adjacent pair straddling a
flip.

**Why the flip is the answer.** `g(lo) = 1` says chair `lo` equals its
prediction. `g(lo+1) = 0` says chair `lo+1` differs from *its*
prediction, and consecutive predictions are opposites — so chair `lo+1`
equals chair `lo`. If `lo + 1 = n + 1` that is the wrap pair `(n, 1)`,
and `! n` is exactly the right thing to print.

**The free endpoint is the whole trick.** `g(n+1) = 0` needs no query:
chair `n+1` is chair 1, whose color you already know, and its index
parity is even because `n` is odd. Querying chair `n` instead to
establish the right end costs one extra question.

```
budget spent  = 1 (chair 1) + ⌈log₂ n⌉ (the search)
n = 2·10⁵     = 1 + 18 = 19   ≤ 20        <- fits
naive version = 2 + 18 = 20   ≤ 20        <- fits with zero slack
```

**Read it as:** the search interval has width `n` and halves each
question, so 18 questions pin it to width 1; knowing chair 1 costs one
more.

- `g(i)` — "chair `i` still obeys the alternation that started at
  chair 1"
- `c` — the color of chair 1, the reference the prediction is built on
- `⌈ ⌉` — round up to the next integer

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static BufferedReader in = new BufferedReader(
            new InputStreamReader(System.in));

    static char ask(int i) throws IOException {
        System.out.println("? " + i);
        System.out.flush();              // omit -> idle limit
        return in.readLine().trim().charAt(0);
    }

    public static void main(String[] args) throws IOException {
        int n = Integer.parseInt(in.readLine().trim());
        char c1 = ask(1);
        // g(i): does chair i still obey alternation started at 1?
        // g(1) = 1, and g(n+1) = 0 free because n is odd
        int lo = 1, hi = n + 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;   // always in [2, n]
            boolean same = ask(mid) == c1;
            boolean g = same == ((mid & 1) == 1);
            if (g) lo = mid;
            else hi = mid;
        }
        System.out.println("! " + lo);   // chairs lo and lo+1 match
        System.out.flush();
    }
}
```

**How this was verified.** No sample diff is possible, so a local
interactor plays the grader: it holds a coloring, answers `? i`,
rejects out-of-range chairs, aborts on question 21, and finally checks
that the reported `i` really satisfies `color(i) == color(i mod n + 1)`.
179 cases — for `n ∈ {3,5,7,9,11,15,21}` **every** single-break
coloring in both color polarities (that is the adversarial family,
since the answer is then unique), arbitrary random colorings, and
`n = 199 999` with the break at the first, middle and last positions.
Zero wrong answers; worst case **19** questions of the 20 allowed. On
the sample coloring `R B B R B` it reports `2` — the sample's answer —
in 3 questions.

## 6. Complexity

| Approach | Queries at n=2·10⁵ | Space | Verdict |
|---|---|---|---|
| Scan neighbours in order | up to 200 000 | `O(1)` | 10⁴× over budget |
| Random probing | unbounded | `O(1)` | fails on a unique break |
| Binary search, query chair `n` | `2 + ⌈log₂ n⌉` = 20 | `O(1)` | fits, zero slack |
| **Binary search, free endpoint** | **`1 + ⌈log₂ n⌉` = 19** | `O(1)` | accepted |

Compute time is irrelevant: 19 round trips. Only the query cap and the
idleness timer exist.

## 7. Gotchas

- **`hi = n + 1`, not `n`.** Chair `n+1` is chair 1 and its `g` is `0`
  for free. Starting at `hi = n` forces a query you do not have to
  spend — and at `n = 2·10⁵` that leaves you sitting exactly on the
  cap with no margin for an off-by-one.
- **The parity XOR is easy to invert.** `g = same == (mid is odd)`. If
  you write `g = same` you binary-search the wrong predicate and return
  a pair that differs. Test `n = 3` by hand: it catches it instantly.
- **Odd `n` is load-bearing.** For even `n` the alternating coloring
  `R B R B …` has no answer at all, and the free endpoint argument
  collapses because `n+1` would be odd. Say this out loud; it is the
  proof that the problem is well posed.
- **`! n` is a legal answer** and means the wrap pair `(n, 1)`. A
  solution that never emits `n` is wrong on every coloring that
  alternates perfectly around the circle.
- **Compare one character, and `trim()` first.** The reply is `R` or
  `B`; a stray `\r` makes `charAt(0)` fine but `equals("R")` false.
- **Never `FastIO`.** The toolkit's `StringBuilder` harness
  (`00-Java-Toolkit.md` §3) flushes once at exit — instant idleness
  limit here.

## 8. Interview angle

- **The probe** is whether you justify *existence* before you search.
  "An odd cycle is not 2-colorable, so a monochromatic edge must exist"
  is the sentence the interviewer is waiting for; jumping straight to
  binary search without it looks like pattern matching.
- **The technique has a name worth using:** discrete intermediate value
  theorem. A predicate true at one end and false at the other has a
  flip, and binary search finds a flip in `log n` probes even when the
  predicate is not globally monotone — there may be many breaks, and
  you are guaranteed to land on one of them, not on "the first" one.
- **The follow-up** is `k` colors instead of 2, or "find *all* the
  breaks". All breaks is `Ω(n)` because they can be everywhere; the
  right answer is that binary search finds *a* witness, never a census.
- **Transfers to** LC 162 Find Peak Element and LC 852 Peak Index in a
  Mountain Array — both are "the ends disagree, so binary-search the
  disagreement" — and to bisecting a flaky commit range, which is the
  same argument with `git bisect` playing the grader.
