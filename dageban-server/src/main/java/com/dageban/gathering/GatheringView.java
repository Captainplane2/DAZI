package com.dageban.gathering;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;

class GatheringView {
    public long id, initiatorId;
    public String initiatorSchool, category, title, description;
    public LocalDateTime startTime, endTime, createdAt;
    public int freeCancelMinutes, attendanceWindowMinutes, minPeople, maxPeople, currentPeople;
    public int genderLimit, schoolScope, costType, status, roomStatus;
    public BigDecimal budgetPerPerson, lat, lng;
    public String poiId, locationName, address;
    public Integer distanceMeters;
    public List<Member> members;
    public List<String> presetTags, customTags, recommendReasons;
    public Double recommendScore;
    public Boolean timeConflict;
    public String creditLevel;
    public Object feedbackSummary;
    @JsonIgnore public int initiatorScore;
    @JsonIgnore public String presetTagsJson, customTagsJson;

    public int getRemainingPeople() { return maxPeople - currentPeople; }

    record Member(long gatheringId, long userId, int role, String nickname, String avatar,
                  String schoolCode, int verifyLevel, int gender, Integer attendanceStatus, LocalDateTime attendanceAt) {}
}
