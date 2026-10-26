package de.mwmrs.nexura.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InlineRendererTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{'type':'text','text':'<script>&'}                                      | &lt;script&gt;&amp;",
            "{'type':'text','text':'x','marks':[{'type':'code'},{'type':'bold'}]}     | <strong><code>x</code></strong>",
            "{'type':'text','text':'x','marks':[{'type':'italic'},{'type':'link','attrs':{'href':'/a'}}]} | <a href=\"/a\"><em>x</em></a>",
            "{'type':'text','text':'x','marks':[{'type':'link','attrs':{'href':'https://e.org/?a=1&b=2'}}]} | <a href=\"https://e.org/?a=1&amp;b=2\" rel=\"noopener noreferrer\">x</a>",
            "{'type':'text','text':'x','marks':[{'type':'link','attrs':{'href':'https://e.org','target':'_blank'}}]} | <a href=\"https://e.org\" target=\"_blank\" rel=\"noopener noreferrer\">x</a>",
            "{'type':'text','text':'x','marks':[{'type':'link','attrs':{'href':'javascript:alert(1)'}}]} | x",
            "{'type':'text','text':'x','marks':[{'type':'link','attrs':{'href':'/a','target':'_top'}}]} | <a href=\"/a\">x</a>",
            "{'type':'text','text':'x','marks':[{'type':'unknown'}]}                   | x",
            "{'type':'hardBreak'}                                                      | <br>"})
    void rendersMarksAndEscapes(String node, String expected) throws IOException {
        assertEquals(expected, InlineRenderer.render(JSON.readTree("[" + node.replace('\'', '"') + "]")));
    }
}
