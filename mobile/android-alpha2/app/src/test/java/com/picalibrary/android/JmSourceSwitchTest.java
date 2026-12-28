package com.picalibrary.android;

import android.app.Application;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.assertEquals;

/** Source selection must never submit JM search terms to a different provider. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class)
public final class JmSourceSwitchTest {
    private static final String[] OTHER={"pica","eh","exh","all"};

    @Test public void leavingJmDropsSubmittedAuthorAndUnsubmittedTagDraft(){
        for(String to:OTHER){
            assertEquals(to,"",PicaBrowseActivity.sourceKeyword("jm",to,"QA Writer"));
            assertEquals(to,"",PicaBrowseActivity.sourceKeyword("jm",to,"  校園  "));
        }
    }

    @Test public void enteringJmDoesNotCarryAnotherProvidersKeywordOrDraft(){
        for(String from:OTHER){
            assertEquals(from,"",PicaBrowseActivity.sourceKeyword(from,"jm","female:glasses"));
            assertEquals(from,"",PicaBrowseActivity.sourceKeyword(from,"jm","  未提交的搜索词  "));
        }
    }

    @Test public void reselectingCurrentSourceKeepsTheOriginalSpelling(){
        assertEquals("校園",PicaBrowseActivity.sourceKeyword("jm","jm","校園"));
        for(String source:OTHER){
            assertEquals(source,"QA Writer",PicaBrowseActivity.sourceKeyword(source,source,"QA Writer"));
        }
    }
}
