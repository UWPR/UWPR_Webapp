package org.yeastrc.project;

import junit.framework.TestCase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Guards Researcher.compareTo against a researcher with no last name, first name or email. The three
 * columns allow null, and compareTo threw a NullPointerException when Groups.getMembers sorted a
 * group that had such a member.
 */
public class ResearcherTest extends TestCase
{
    public final void testCompareToOrdersByLastNameThenFirstNameThenEmail()
    {
        Researcher adams = researcher("Adams", "Zoe", "z@example.org");
        Researcher baker = researcher("Baker", "Amy", "a@example.org");
        Researcher bakerBob = researcher("Baker", "Bob", "a@example.org");
        Researcher bakerBobLaterEmail = researcher("Baker", "Bob", "b@example.org");

        assertTrue("A researcher should sort before one with a later last name", adams.compareTo(baker) < 0);
        assertTrue("With the same last name, the earlier first name should sort first", baker.compareTo(bakerBob) < 0);
        assertTrue("With the same full name, the earlier email should sort first",
                bakerBob.compareTo(bakerBobLaterEmail) < 0);
        assertEquals("Researchers with the same full name and email should compare as equal",
                0, bakerBob.compareTo(researcher("Baker", "Bob", "a@example.org")));
    }

    public final void testCompareToSortsNullBeforeAnyValue()
    {
        Researcher noLastName = researcher(null, "Amy", "a@example.org");
        Researcher noFirstName = researcher("Baker", null, "a@example.org");
        Researcher noEmail = researcher("Baker", "Amy", null);
        Researcher complete = researcher("Baker", "Amy", "a@example.org");

        assertTrue("A null last name should sort first", noLastName.compareTo(complete) < 0);
        assertTrue("A null last name should sort first", complete.compareTo(noLastName) > 0);
        assertTrue("A null first name should sort first", noFirstName.compareTo(complete) < 0);
        assertTrue("A null first name should sort first", complete.compareTo(noFirstName) > 0);
        assertTrue("A null email should sort first", noEmail.compareTo(complete) < 0);
        assertTrue("A null email should sort first", complete.compareTo(noEmail) > 0);
        assertEquals("Two researchers with no names and no email should compare as equal",
                0, researcher(null, null, null).compareTo(researcher(null, null, null)));
    }

    public final void testSortWithNullNames()
    {
        Researcher noLastName = researcher(null, "Amy", "a@example.org");
        Researcher adams = researcher("Adams", "Zoe", "z@example.org");
        Researcher baker = researcher("Baker", "Amy", "a@example.org");

        List<Researcher> researchers = new ArrayList<Researcher>();
        researchers.add(baker);
        researchers.add(noLastName);
        researchers.add(adams);
        Collections.sort(researchers);

        assertSame("The researcher with no last name should be first", noLastName, researchers.get(0));
        assertSame(adams, researchers.get(1));
        assertSame(baker, researchers.get(2));
    }

    private static Researcher researcher(String lastName, String firstName, String email)
    {
        Researcher researcher = new Researcher();
        researcher.setLastName(lastName);
        researcher.setFirstName(firstName);
        researcher.setEmail(email);
        return researcher;
    }
}
