package party

import (
	"sort"

	"github.com/KabirSinghBhatia/BitChord/backend/clock"
)

// SongRequest represents a song proposed by a member waiting for approval.
type SongRequest struct {
	Id              string `json:"id"`
	Track           *Track `json:"track"`
	RequestedBy     string `json:"requestedBy"`
	RequestedByName string `json:"requestedByName"`
	CreatedAtMs     int64  `json:"createdAtMs"`
}

// VoteSnapshot holds per-song vote state (1 account = 1 vote per song).
type VoteState struct {
	Voters map[string]bool
	Count  int
}

// JukeboxState stores pending song requests and per-track vote maps for a party.
type JukeboxState struct {
	PendingRequests []*SongRequest        `json:"pendingRequests"`
	TrackVotes      map[string]*VoteState `json:"-"`
}

func NewJukeboxState() *JukeboxState {
	return &JukeboxState{
		PendingRequests: make([]*SongRequest, 0),
		TrackVotes:      make(map[string]*VoteState),
	}
}

func (j *JukeboxState) getOrCreateVote(videoId string) *VoteState {
	if j.TrackVotes == nil {
		j.TrackVotes = make(map[string]*VoteState)
	}
	v, ok := j.TrackVotes[videoId]
	if !ok {
		v = &VoteState{
			Voters: make(map[string]bool),
			Count:  0,
		}
		j.TrackVotes[videoId] = v
	}
	return v
}

// ToggleVote enforces 1 account = 1 vote per track (returns current vote count and whether voted).
func (j *JukeboxState) ToggleVote(accountId, videoId string) (int, bool) {
	v := j.getOrCreateVote(videoId)
	if v.Voters[accountId] {
		delete(v.Voters, accountId)
	} else {
		v.Voters[accountId] = true
	}
	v.Count = len(v.Voters)
	return v.Count, v.Voters[accountId]
}

func (j *JukeboxState) VoteCount(videoId string) int {
	if j == nil || j.TrackVotes == nil {
		return 0
	}
	if v, ok := j.TrackVotes[videoId]; ok {
		return v.Count
	}
	return 0
}

func (p *Party) ensureJukebox() *JukeboxState {
	if p.Jukebox == nil {
		p.Jukebox = NewJukeboxState()
	}
	return p.Jukebox
}

// RequestSong adds a song to the pending approval queue.
func (p *Party) RequestSong(member *Member, track *Track) (*SongRequest, error) {
	if track == nil || track.VideoId == "" {
		return nil, NewPartyError(422, "invalid_track", "Track must include videoId.")
	}
	jb := p.ensureJukebox()

	// Avoid duplicate pending request for the exact same videoId
	for _, existing := range jb.PendingRequests {
		if existing.Track != nil && existing.Track.VideoId == track.VideoId {
			return existing, nil
		}
	}

	req := &SongRequest{
		Id:              randomHex(6),
		Track:           track,
		RequestedBy:     member.UserId,
		RequestedByName: member.DisplayName,
		CreatedAtMs:     clock.NowMs(),
	}
	jb.PendingRequests = append(jb.PendingRequests, req)
	p.Touch()
	return req, nil
}

// ApproveRequest moves a pending song request into the main upcoming queue.
func (p *Party) ApproveRequest(member *Member, requestId string, playNext bool) (*Track, error) {
	if !member.IsHost {
		return nil, NewPartyError(403, "host_only", "Only the host or admin can approve song requests.")
	}
	jb := p.ensureJukebox()
	idx := -1
	for i, r := range jb.PendingRequests {
		if r.Id == requestId {
			idx = i
			break
		}
	}
	if idx == -1 {
		return nil, NewPartyError(404, "request_not_found", "Song request not found.")
	}

	req := jb.PendingRequests[idx]
	jb.PendingRequests = append(jb.PendingRequests[:idx], jb.PendingRequests[idx+1:]...)

	ok, reason := p.Playback.AddUpcoming(&member.MemberId, []*Track{req.Track}, playNext)
	if !ok {
		if reason == "queue_full" {
			return nil, NewPartyError(409, "queue_full", "Upcoming queue is full.")
		}
		return nil, NewPartyError(409, reason, "Could not add approved song to queue.")
	}

	p.SortUpcomingByVotes()
	p.Playback.touchQueue(&member.MemberId)
	p.Touch()
	return req.Track, nil
}

// RejectRequest removes a pending song request without adding it to the queue.
func (p *Party) RejectRequest(member *Member, requestId string) error {
	if !member.IsHost {
		return NewPartyError(403, "host_only", "Only the host or admin can reject song requests.")
	}
	jb := p.ensureJukebox()
	idx := -1
	for i, r := range jb.PendingRequests {
		if r.Id == requestId {
			idx = i
			break
		}
	}
	if idx == -1 {
		return NewPartyError(404, "request_not_found", "Song request not found.")
	}
	jb.PendingRequests = append(jb.PendingRequests[:idx], jb.PendingRequests[idx+1:]...)
	p.Touch()
	return nil
}

// VoteTrack toggles a single vote (1 account = 1 vote) on a queued track and re-sorts upcoming items.
func (p *Party) VoteTrack(member *Member, videoId string) (int, bool, error) {
	if videoId == "" {
		return 0, false, NewPartyError(422, "missing_track", "vote requires videoId.")
	}
	jb := p.ensureJukebox()
	accountKey := member.UserId
	if accountKey == "" {
		accountKey = member.MemberId
	}
	count, voted := jb.ToggleVote(accountKey, videoId)
	p.SortUpcomingByVotes()
	p.Playback.touchQueue(&member.MemberId)
	p.Touch()
	return count, voted, nil
}

// SortUpcomingByVotes sorts tracks after QueueIndex by descending vote count while preserving relative order on ties.
func (p *Party) SortUpcomingByVotes() {
	jb := p.ensureJukebox()
	startIdx := p.Playback.QueueIndex + 1
	if startIdx < 0 {
		startIdx = 0
	}
	if startIdx >= len(p.Playback.Queue) {
		return
	}
	upcoming := p.Playback.Queue[startIdx:]
	sort.SliceStable(upcoming, func(i, j int) bool {
		vi := jb.VoteCount(upcoming[i].VideoId)
		vj := jb.VoteCount(upcoming[j].VideoId)
		return vi > vj
	})
}

// QueueWithVotesWire builds queue items enriched with vote counts.
func (p *Party) QueueWithVotesWire() map[string]interface{} {
	jb := p.ensureJukebox()
	items := make([]map[string]interface{}, 0, len(p.Playback.Queue))
	for _, tr := range p.Playback.Queue {
		if tr == nil {
			continue
		}
		votes := jb.VoteCount(tr.VideoId)
		voters := make([]string, 0)
		if vs, ok := jb.TrackVotes[tr.VideoId]; ok {
			for acct, active := range vs.Voters {
				if active {
					voters = append(voters, acct)
				}
			}
		}
		sort.Strings(voters)
		item := map[string]interface{}{
			"videoId":      tr.VideoId,
			"title":        tr.Title,
			"artist":       tr.Artist,
			"fromAutoplay": tr.FromAutoplay,
			"voteCount":    votes,
			"voters":       voters,
		}
		if tr.ThumbnailUrl != nil {
			item["thumbnailUrl"] = *tr.ThumbnailUrl
		}
		if tr.DurationMs != nil {
			item["durationMs"] = *tr.DurationMs
		}
		items = append(items, item)
	}
	return map[string]interface{}{
		"seq":             p.Playback.QueueSeq,
		"index":           p.Playback.QueueIndex,
		"items":           items,
		"pendingRequests": jb.PendingRequests,
	}
}

