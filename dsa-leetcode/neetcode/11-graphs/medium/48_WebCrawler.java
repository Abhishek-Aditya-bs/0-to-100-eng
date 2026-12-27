/*
Problem 48: Web Crawler  [Graphs | Medium]
LeetCode: 1236 - https://leetcode.com/problems/web-crawler/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a startUrl and an interface HtmlParser, crawl all links that are under the SAME HOSTNAME as
startUrl. Rules:
  - Start from startUrl.
  - Use HtmlParser.getUrls(url) to fetch all links on a page.
  - Do not crawl the same link twice.
  - Only explore links under the same hostname as startUrl.
Return all crawled URLs in any order. All URLs use the http protocol with no port, e.g.
"http://leetcode.com/problems" and "http://leetcode.com/contest" share hostname "leetcode.com",
but "http://example.org/test" and "http://example.com/abc" do not.
Constraints: 1 <= total urls <= 1000; URL length <= 300; hostnames are valid and lowercased.

Example:
Input: urls = ["http://news.yahoo.com","http://news.yahoo.com/news",
               "http://news.yahoo.com/news/topics/","http://news.google.com",
               "http://news.yahoo.com/us"],
       edges = [[2,0],[2,1],[3,2],[3,1],[0,4]],
       startUrl = "http://news.yahoo.com/news/topics/"
Output: ["http://news.yahoo.com","http://news.yahoo.com/news",
         "http://news.yahoo.com/news/topics/","http://news.yahoo.com/us"]
Explanation: All reachable URLs whose hostname is "news.yahoo.com" are returned;
  "http://news.google.com" is excluded (different hostname).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This is inherently a graph traversal; there isn't a meaningfully different "brute force". The
naive concern is forgetting to dedupe, which would loop forever on cyclic link structures, or
re-fetching pages repeatedly. The straightforward correct approach is simply DFS/BFS with a
visited set — same as the optimal. Without a visited set you'd revisit nodes endlessly.

--- OPTIMAL (how I'd explain it in an interview) ---
Extract the target hostname from startUrl (the substring after "http://" up to the next '/').
Do BFS or DFS from startUrl using a HashSet of visited URLs to avoid recrawling. For each popped
URL, call HtmlParser.getUrls; for each returned link, if it shares the hostname AND hasn't been
visited, mark it visited and enqueue it. Return the visited set. Each page is fetched once, so
this is O(V+E) over the link graph (V urls, E links). BFS avoids deep recursion (safer crawler).
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

class WebCrawler {

    // HtmlParser interface as given by the problem.
    interface HtmlParser {
        List<String> getUrls(String url);
    }

    public List<String> crawl(String startUrl, HtmlParser htmlParser) {
        String host = hostnameOf(startUrl);          // hostname we must stay within
        Set<String> visited = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(startUrl);
        visited.add(startUrl);

        while (!queue.isEmpty()) {
            String url = queue.poll();
            for (String next : htmlParser.getUrls(url)) {
                // only follow same-host, not-yet-seen links
                if (!visited.contains(next) && hostnameOf(next).equals(host)) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        return new ArrayList<>(visited);
    }

    // hostname = chars after "http://" up to the next '/' (or end of string)
    private String hostnameOf(String url) {
        int start = url.indexOf("//") + 2;            // skip past "http://"
        int end = url.indexOf('/', start);
        return end == -1 ? url.substring(start) : url.substring(start, end);
    }

    public static void main(String[] args) {
        WebCrawler s = new WebCrawler();

        // Build a tiny mock HtmlParser from urls + edges to exercise crawl().
        String[] urls = {
                "http://news.yahoo.com", "http://news.yahoo.com/news",
                "http://news.yahoo.com/news/topics/", "http://news.google.com",
                "http://news.yahoo.com/us"
        };
        int[][] edges = {{2, 0}, {2, 1}, {3, 2}, {3, 1}, {0, 4}};
        java.util.Map<String, List<String>> graph = new java.util.HashMap<>();
        for (String u : urls) graph.put(u, new ArrayList<>());
        for (int[] e : edges) graph.get(urls[e[0]]).add(urls[e[1]]);

        HtmlParser parser = url -> graph.getOrDefault(url, List.of());
        List<String> result = s.crawl("http://news.yahoo.com/news/topics/", parser);
        java.util.Collections.sort(result); // sort only to make output deterministic for printing
        System.out.println(result);
        // [http://news.yahoo.com, http://news.yahoo.com/news,
        //  http://news.yahoo.com/news/topics/, http://news.yahoo.com/us]
    }
}

/* COMPLEXITY: Time O(V+E), Space O(V) for the visited set.
   TIPS/GOTCHAS: Parse hostname as the text between "//" and the next '/'. ALWAYS dedupe with a
   visited set or cyclic links loop forever. Add startUrl to visited up front. BFS is preferred
   over recursive DFS to avoid stack overflow on deep link chains. */
