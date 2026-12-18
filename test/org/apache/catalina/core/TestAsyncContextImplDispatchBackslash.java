/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.catalina.core;

import java.io.IOException;

import javax.servlet.AsyncContext;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;
import org.apache.tomcat.util.scan.StandardJarScanner;

/*
 * Tests for AsyncContext.dispatch() with a request URI that contains an encoded reverse solidus. These need the
 * connector to accept a (decoded) backslash in the request URI. In Tomcat 9 that is a JVM wide setting that is read
 * when CoyoteAdapter is loaded so these tests need to be in a separate test class.
 */
public class TestAsyncContextImplDispatchBackslash extends TomcatBaseTest {

    /*
     * Needs to be set before CoyoteAdapter is loaded so it applies to the entire test class.
     */
    @BeforeClass
    public static void allowBackslash() {
        System.setProperty("org.apache.catalina.connector.CoyoteAdapter.ALLOW_BACKSLASH", "true");
    }


    /*
     * Path parameters are removed before the request URI is decoded so an encoded solidus or reverse solidus within one
     * is not a separator. The path used for the dispatch is the path that follows the path parameters.
     */
    @Test
    public void testAsyncDispatchEncodedSeparatorInPathParameter() throws Exception {
        doTestAsyncDispatchPaths(new String[][] { { "/test;v=%2fignored/semicolon/foo", "/foo|/foo" },
                { "/test;v=%5cignored/semicolon/foo", "/foo|/foo" } }, "decode", "decode", "decode", "decode", 200);
    }


    @Test
    public void testAsyncDispatchEncodedReverseSolidusDecodeContextDecode() throws Exception {
        doTestAsyncDispatchPaths(
                new String[][] { { "/test%5csemicolon%5cfoo", "/foo|/foo" },
                        { "/test/../test%5cx/../semicolon/foo", "/foo|/foo" } },
                "reject", "decode", "reject", "decode", 200);
    }


    @Test
    public void testAsyncDispatchEncodedReverseSolidusDecodeContextReject() throws Exception {
        doTestAsyncDispatchPaths(new String[][] { { "/test%5csemicolon%5cfoo", "/foo|/foo" } }, "reject", "decode",
                "reject", "reject", 500);
    }


    private void doTestAsyncDispatchPaths(String[][] cases, String encodedSolidusHandling,
            String encodedReverseSolidusHandling, String contextEncodedSolidusHandling,
            String contextEncodedReverseSolidusHandling, int expectedStatus) throws Exception {
        Tomcat tomcat = getTomcatInstance();
        tomcat.getConnector().setEncodedSolidusHandling(encodedSolidusHandling);
        tomcat.getConnector().setEncodedReverseSolidusHandling(encodedReverseSolidusHandling);
        Context context = tomcat.addContext("/test", null);
        context.setEncodedSolidusHandling(contextEncodedSolidusHandling);
        context.setEncodedReverseSolidusHandling(contextEncodedReverseSolidusHandling);
        // Disable class path scanning - it slows the tests down by almost an order of magnitude
        ((StandardJarScanner) context.getJarScanner()).setScanClassPath(false);

        Wrapper w = Tomcat.addServlet(context, "semicolon", new AsyncDispatchPathInfoServlet());
        w.setAsyncSupported(true);
        context.addServletMappingDecoded("/semicolon/*", "semicolon");
        tomcat.start();

        for (String[] testCase : cases) {
            ByteChunk responseBody = new ByteChunk();
            int rc = getUrl("http://localhost:" + getPort() + testCase[0], responseBody, null);

            Assert.assertEquals(testCase[0], expectedStatus, rc);
            if (expectedStatus == 200) {
                Assert.assertEquals(testCase[0], testCase[1], responseBody.toString());
            }
        }
    }


    private static class AsyncDispatchPathInfoServlet extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
            if (req.getAttribute("first") == null) {
                req.setAttribute("first", req.getPathInfo());
                AsyncContext ac = req.startAsync();
                ac.dispatch();
            } else {
                resp.setContentType("text/plain");
                resp.getWriter().print(req.getAttribute("first") + "|" + req.getPathInfo());
            }
        }
    }
}
