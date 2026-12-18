package com.voipbird.omnicrm.service;
import com.voipbird.omnicrm.dto.CallFollowupDtos.*;
import java.util.*;
public interface CallFollowupService {List<Followup> pending();Acknowledgment acknowledge(UUID eventId);}
