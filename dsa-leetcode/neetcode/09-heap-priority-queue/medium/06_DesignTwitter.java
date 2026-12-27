/*
Problem 06: Design Twitter  [Heap / Priority Queue | Medium]
LeetCode: 355 - https://leetcode.com/problems/design-twitter/

--- PROBLEM STATEMENT ---
Design a simplified Twitter supporting these operations:
  Twitter()                         initialize the object.
  postTweet(userId, tweetId)        compose a new tweet by the user.
  getNewsFeed(userId)               return the 10 MOST RECENT tweet ids in the user's news feed,
                                    ordered newest first, from the user and everyone they follow.
  follow(followerId, followeeId)    follower starts following followee.
  unfollow(followerId, followeeId)  follower stops following followee.
Constraints: 1 <= userId, followerId, followeeId, tweetId <= 10^4; at most 3*10^4 total calls. A user
can't follow themselves into duplicate feeds; getNewsFeed returns at most 10 tweets.
Example:
  postTweet(1,5); getNewsFeed(1) -> [5]; follow(1,2); postTweet(2,6); getNewsFeed(1) -> [6,5];
  unfollow(1,2); getNewsFeed(1) -> [5].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store every tweet in one global list with a timestamp. For getNewsFeed, scan ALL tweets, keep only
those from the user or people they follow, sort by timestamp descending, and take the first 10. Each
feed call is O(T log T) over all tweets ever posted — fine for tiny inputs but it rescans the entire
history every time, which scales poorly.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep per-user tweet lists (each entry a (timestamp, tweetId)) and a per-user followee set. A global
monotonic counter timestamps tweets so we can order across users. For getNewsFeed, gather the relevant
users (self + followees), and do a k-way merge of their newest tweets using a MAX-heap keyed on
timestamp: push each user's latest tweet, pop the newest, then push that user's previous tweet, until
we collect 10. This touches only the few newest tweets per user instead of all history.
*/

import java.util.*;

class DesignTwitter {
    private int timer = 0;                                   // global monotonic clock for ordering
    private final Map<Integer, List<int[]>> tweets = new HashMap<>();   // userId -> list of [time, tweetId]
    private final Map<Integer, Set<Integer>> follows = new HashMap<>(); // userId -> set of followees

    public DesignTwitter() { }

    public void postTweet(int userId, int tweetId) {
        tweets.computeIfAbsent(userId, x -> new ArrayList<>())
              .add(new int[]{timer++, tweetId});             // record with increasing timestamp
    }

    public List<Integer> getNewsFeed(int userId) {
        // Max-heap on timestamp: [time, tweetId, ownerId, indexInOwnerList].
        PriorityQueue<int[]> maxHeap = new PriorityQueue<>((a, b) -> b[0] - a[0]);

        // Relevant users = self + everyone they follow.
        Set<Integer> users = new HashSet<>();
        users.add(userId);
        users.addAll(follows.getOrDefault(userId, Collections.emptySet()));

        // Seed heap with each user's MOST RECENT tweet (last index of their list).
        for (int u : users) {
            List<int[]> list = tweets.get(u);
            if (list != null && !list.isEmpty()) {
                int idx = list.size() - 1;
                int[] t = list.get(idx);
                maxHeap.offer(new int[]{t[0], t[1], u, idx});
            }
        }

        // Pop the 10 newest via k-way merge; after popping a user's tweet, push their previous one.
        List<Integer> feed = new ArrayList<>();
        while (!maxHeap.isEmpty() && feed.size() < 10) {
            int[] cur = maxHeap.poll();
            feed.add(cur[1]);                                // tweetId, newest first
            int owner = cur[2], prevIdx = cur[3] - 1;
            if (prevIdx >= 0) {
                int[] t = tweets.get(owner).get(prevIdx);    // next-older tweet from same user
                maxHeap.offer(new int[]{t[0], t[1], owner, prevIdx});
            }
        }
        return feed;
    }

    public void follow(int followerId, int followeeId) {
        if (followerId == followeeId) return;                // following yourself adds nothing
        follows.computeIfAbsent(followerId, x -> new HashSet<>()).add(followeeId);
    }

    public void unfollow(int followerId, int followeeId) {
        Set<Integer> set = follows.get(followerId);
        if (set != null) set.remove(followeeId);             // safe even if not following
    }

    public static void main(String[] args) {
        DesignTwitter tw = new DesignTwitter();
        tw.postTweet(1, 5);
        System.out.println(tw.getNewsFeed(1));   // [5]
        tw.follow(1, 2);
        tw.postTweet(2, 6);
        System.out.println(tw.getNewsFeed(1));   // [6, 5]
        tw.unfollow(1, 2);
        System.out.println(tw.getNewsFeed(1));   // [5]
    }
}

/* COMPLEXITY: postTweet O(1), follow/unfollow O(1), getNewsFeed O(F + 10 log F) where F = #followees
   (only newest tweets are merged). Space O(users + tweets). TIPS/GOTCHAS: Always include the user's
   OWN tweets; a global timestamp lets you order tweets across different users; cap the feed at 10. */
