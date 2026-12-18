package com.voipbird.omnicrm.service.impl;
import static org.junit.jupiter.api.Assertions.*;
import com.voipbird.omnicrm.dto.WhatsAppBotDtos.*;
import com.voipbird.omnicrm.repository.WhatsAppBotRepository;
import com.voipbird.omnicrm.exception.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
class WhatsAppBotSettingsTest {
 @Test void disabledByDefault(){assertFalse(WhatsAppBotRepository.defaults().enabled());assertDoesNotThrow(()->WhatsAppBotService.validate(WhatsAppBotRepository.defaults()));}
 @Test void dynamicFieldsAccepted(){var d=WhatsAppBotRepository.defaults();var q=List.of(new Question("Name","Your name?","NAME"),new Question("Branch","Which branch?","TEXT"),new Question("Request","What do you need?","TEXT"));assertDoesNotThrow(()->WhatsAppBotService.validate(new Settings(true,d.welcome(),d.returning(),d.unnamed(),d.completion(),30,q)));}
 @Test void duplicateLabelsRejected(){var d=WhatsAppBotRepository.defaults();assertThrows(ApiException.class,()->WhatsAppBotService.validate(new Settings(true,d.welcome(),d.returning(),d.unnamed(),d.completion(),30,List.of(new Question("Name","Question","NAME"),new Question("name","Question","TEXT")))));}
 @Test void enabledNeedsName(){var d=WhatsAppBotRepository.defaults();assertThrows(ApiException.class,()->WhatsAppBotService.validate(new Settings(true,d.welcome(),d.returning(),d.unnamed(),d.completion(),30,List.of(new Question("Department","Question","TEXT")))));}
}
