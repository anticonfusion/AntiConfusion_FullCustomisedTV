package com.anticonfusion.cinemahome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A snapshot of the Movies directories represented in one library scan. */
final class MovieTree {
    static final class Node {
        final String id, name;
        final List<Node> children;
        final List<MovieEntry> videos, samples;
        final int count;

        private Node(MovieTree folder, boolean inlineMovies) {
            id = folder.id;
            name = folder.name;
            List<MovieEntry> films = new ArrayList<>(folder.videos);
            List<Node> dirs = new ArrayList<>(folder.dirs.size());
            int total = films.size();
            for (MovieTree child : folder.dirs.values()) {
                boolean category = "Movies".equals(id) && ("Singles".equalsIgnoreCase(child.name)
                        || "Collections".equalsIgnoreCase(child.name));
                Node node = new Node(child, inlineMovies || category);
                // Build from the leaves up. Keep the two category tiles, but surface a
                // sole descendant as its original playable entry, including its source URI.
                if (inlineMovies && node.count==1) films.add(node.videos.get(0));
                else dirs.add(node);
                total += node.count;
            }
            films.sort(Comparator.comparing((MovieEntry v) -> v.title, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(v -> v.id));
            videos = Collections.unmodifiableList(films);
            dirs.sort(Comparator.comparing((Node n) -> n.name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(n -> n.id));
            children = Collections.unmodifiableList(dirs);
            count = total;

            // Take one cover from each branch before reusing any branch.
            List<MovieEntry> covers = new ArrayList<>(3);
            for (int i = 0; i < 3 && covers.size() < 3; i++) {
                for (Node child : children) {
                    if (i < child.samples.size()) covers.add(child.samples.get(i));
                    if (covers.size() == 3) break;
                }
                if (covers.size() < 3 && i < videos.size()) covers.add(videos.get(i));
            }
            samples = Collections.unmodifiableList(covers);
        }
    }

    private final String id, name;
    private final Map<String, MovieTree> dirs = new HashMap<>();
    private final List<MovieEntry> videos = new ArrayList<>();

    private MovieTree(String id, String name) {
        this.id = id;
        this.name = name;
    }

    static Node build(List<MovieEntry> entries) {
        MovieTree root = new MovieTree("Movies", "Movies");
        for (MovieEntry entry : entries) {
            if (entry == null || entry.kind != MovieEntry.Kind.VIDEO || entry.id == null) continue;
            String path = entry.id;
            int start = path.startsWith("/storage/") ? "/storage/".length() : 0;
            int driveEnd = path.indexOf('/', start);
            if (driveEnd <= start || MovieIndex.ignored(path.substring(start, driveEnd))
                    || path.contains("/Memories/") || !MovieIndex.inMovies(path.substring(driveEnd + 1))) continue;
            MovieTree folder = root;
            int from = driveEnd + "/Movies/".length();
            int end;
            while ((end = path.indexOf('/', from)) >= 0) {
                String name = path.substring(from, end);
                folder = folder.dirs.computeIfAbsent(path.substring(0, end), key -> new MovieTree(key, name));
                from = end + 1;
            }
            folder.videos.add(entry);
        }
        return new Node(root,false);
    }
}
