package com.anticonfusion.cinemahome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Selection for the two libraries, the movie folder grid and the active Iris playlist.
 * Memories retains its own separate browsing stack. */
final class MovieRoute {
    static final int PAGE = 6;
    static final int MOVIES = 0, MEMORIES = 1;
    private final List<MovieTree.Node> path = new ArrayList<>();
    private final Map<String,String> lastMovie = new HashMap<>();
    private MovieTree.Node root = MovieTree.build(Collections.emptyList());
    private boolean direct;
    int selected;

    boolean choosing() { return path.isEmpty(); }
    MovieTree.Node folder() { return choosing() ? root : path.get(path.size()-1); }
    private boolean inSingles() { return path.size()>=2 && "Singles".equalsIgnoreCase(path.get(1).name); }
    boolean singles() { return path.size()==2 && inSingles(); }
    private boolean inCollections() {
        return path.size()>=2 && "Collections".equalsIgnoreCase(path.get(1).name);
    }
    // Collections can mix films with genuine subcollections at any depth.
    // Multi-film subfolders under Singles retain their Mosaic grid.
    private boolean irisFolders() {
        return singles() || (inCollections() && (path.size()==2 || !folder().videos.isEmpty()));
    }
    private boolean opensInIris() {
        return irisFolders() || (folder().children.isEmpty() && !inSingles());
    }
    boolean iris() { return !choosing() && (direct || opensInIris()); }
    List<MovieEntry> playlist() {
        if (!iris()) return Collections.emptyList();
        if (!irisFolders() || folder().children.isEmpty()) return folder().videos;
        List<MovieEntry> items=new ArrayList<>(size());
        items.addAll(folder().videos);
        for (MovieTree.Node child:folder().children)
            items.add(new MovieEntry(child.id,child.name,null,null,0,MovieEntry.Kind.MOVIE_FOLDER));
        return Collections.unmodifiableList(items);
    }
    void remember(String id) { if (iris()) lastMovie.put(folder().id,id); }
    String last(String fallback) { return lastMovie.getOrDefault(folder().id,fallback); }
    int columns() { return Math.min(3,Math.max(1,size())); }
    // In a mixed grid, each local movie has its own slot before the subfolders.
    int size() { return choosing() ? 2 : folder().videos.size()+folder().children.size(); }
    boolean loose(int slot) { return !choosing() && slot>=0 && slot<folder().videos.size(); }
    boolean labelFolders() { return path.size()>1 || (!choosing() && !folder().videos.isEmpty()); }
    MovieTree.Node tile(int slot) {
        return choosing() ? root : folder().children.get(slot-folder().videos.size());
    }

    private String tileId(int slot) {
        return loose(slot) ? folder().videos.get(slot).id : tile(slot).id;
    }

    void chooser(int focus) {
        path.clear();
        direct=false;
        selected=focus;
    }

    void open() {
        if (iris() || (choosing() && selected==MEMORIES)) return;
        if (loose(selected)) {
            direct=true;
            // An explicit movie selection takes precedence over the last title seen in Iris.
            remember(tileId(selected));
        } else path.add(tile(selected));
        selected=0;
    }

    void openIrisFolder(int slot) {
        if (!irisFolders() || slot<folder().videos.size() || slot>=size()) return;
        MovieTree.Node child=tile(slot);
        remember(child.id);
        path.add(child);
        selected=0;
    }

    private int find(String id) {
        if (id==null) return 0;
        String prefix=id+"/";
        for (int i=0;i<size();i++) {
            String candidate=tileId(i);
            if (candidate.equals(id)) return i;
            // A rescan can turn a folder into its one remaining file or vice versa.
            if (loose(i) ? candidate.startsWith(prefix) : id.startsWith(candidate+"/")) return i;
        }
        return 0;
    }

    void back() {
        if (direct) {
            direct=false;
            selected=find(last(null));
        } else if (!choosing()) {
            MovieTree.Node previous=path.remove(path.size()-1);
            selected=choosing()?MOVIES:find(previous.id);
        }
    }

    // A rescan may add, reorder or remove a folder while it is on screen.
    void update(MovieTree.Node tree) {
        root=tree;
        if (choosing()) return;
        String focus=iris()?last(null):tileId(selected);
        path.set(0,root);
        for (int i=1;i<path.size();i++) {
            MovieTree.Node replacement=null;
            for (MovieTree.Node child:path.get(i-1).children)
                if (child.id.equals(path.get(i).id)) { replacement=child; break; }
            if (replacement==null) {
                focus=path.get(i).id;
                path.subList(i,path.size()).clear();
                direct=false;
                break;
            }
            path.set(i,replacement);
        }
        direct=direct && !folder().videos.isEmpty() && !opensInIris();
        selected=0;
        if (focus!=null && size()>0) {
            int slot=find(focus);
            if (iris()) remember(tileId(slot));
            else selected=slot;
        }
    }

    void reset() {
        chooser(MOVIES);
        root=MovieTree.build(Collections.emptyList());
        lastMovie.clear();
    }
}
