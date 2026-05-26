import React, { useState, useRef, useEffect } from 'react';
import { Upload, Send, FileText, X, CheckCircle, AlertCircle, Loader2, Brain, BookOpen, Sparkles } from 'lucide-react';
import ReactMarkdown from 'react-markdown';

interface Message {
  id: string;
  content: string;
  isUser: boolean;
  timestamp: string;
}

const App: React.FC = () => {
  const [file, setFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState('');
  const [uploadStatus, setUploadStatus] = useState<'idle' | 'success' | 'error'>('idle');
  const [errorMessage, setErrorMessage] = useState('');
  const [isDragging, setIsDragging] = useState(false);
  
  const [messages, setMessages] = useState<Message[]>([]);
  const [input, setInput] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const messagesEndRef = useRef<HTMLDivElement>(null);

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  };

  useEffect(() => {
    scrollToBottom();
  }, [messages]);

  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(true);
  };

  const handleDragLeave = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(false);
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(false);

    const droppedFile = e.dataTransfer.files[0];
    if (droppedFile && droppedFile.type === 'application/pdf') {
      setFile(droppedFile);
      setUploadStatus('idle');
      setErrorMessage('');
    } else {
      setErrorMessage('Only PDF files are supported');
      setUploadStatus('error');
    }
  };

  const handleFileSelect = (e: React.ChangeEvent<HTMLInputElement>) => {
    const selectedFile = e.target.files?.[0];
    if (selectedFile) {
      if (selectedFile.type === 'application/pdf') {
        setFile(selectedFile);
        setUploadStatus('idle');
        setErrorMessage('');
      } else {
        setErrorMessage('Only PDF files are supported');
        setUploadStatus('error');
      }
    }
  };

  const pollUploadStatus = async (filename: string, maxAttempts = 120): Promise<boolean> => {
    const pollIntervalMs = 400;

    for (let i = 0; i < maxAttempts; i++) {
      if (i > 0) {
        await new Promise((resolve) => setTimeout(resolve, pollIntervalMs));
      }

      const statusRes = await fetch(
        `http://127.0.0.1:8080/api/documents/upload/status/${encodeURIComponent(filename)}`
      );
      if (!statusRes.ok) continue;

      const statusData = await statusRes.json();
      if (statusData.status === 'completed') return true;
      if (statusData.status === 'failed') {
        setErrorMessage(statusData.message || 'Document processing failed');
        return false;
      }
    }

    setErrorMessage('Document processing timed out. Large PDFs may take a few minutes.');
    return false;
  };

  const handleUpload = async () => {
    if (!file) return;

    const filename = file.name;
    setUploading(true);
    setUploadStatus('idle');
    setUploadProgress('Uploading file...');
    setErrorMessage('');

    const formData = new FormData();
    formData.append('file', file);

    try {
      const response = await fetch('http://127.0.0.1:8080/api/documents/upload', {
        method: 'POST',
        body: formData,
      });

      const data = await response.json();

      if (response.status === 202 || (response.ok && data.message)) {
        setUploadProgress('Processing PDF and building embeddings...');
        const completed = await pollUploadStatus(filename);
        if (completed) {
          setUploadStatus('success');
          setFile(null);
        } else {
          setUploadStatus('error');
        }
      } else {
        setUploadStatus('error');
        setErrorMessage(data.error || 'Failed to upload document');
      }
    } catch (error) {
      console.error('Upload error:', error);
      setUploadStatus('error');
      setErrorMessage('Failed to connect to server. Please ensure the backend is running at http://127.0.0.1:8080');
    } finally {
      setUploading(false);
      setUploadProgress('');
    }
  };

  const handleClearFile = () => {
    setFile(null);
    setUploadStatus('idle');
    setErrorMessage('');
  };

  const handleSendMessage = async () => {
    if (!input.trim() || isLoading) return;

    const question = input.trim();
    const userMessage: Message = {
      id: Date.now().toString(),
      content: question,
      isUser: true,
      timestamp: new Date().toLocaleTimeString(),
    };

    setMessages((prev) => [...prev, userMessage]);
    setInput('');
    setIsLoading(true);

    const aiMessageId = (Date.now() + 1).toString();
    setMessages((prev) => [...prev, {
      id: aiMessageId,
      content: '',
      isUser: false,
      timestamp: new Date().toLocaleTimeString(),
    }]);

    try {
      // Use streaming endpoint
      const response = await fetch('http://127.0.0.1:8080/api/chat/stream', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ question }),
      });

      if (!response.ok) {
        throw new Error('Failed to connect to server');
      }

      const reader = response.body?.getReader();
      const decoder = new TextDecoder();

      if (!reader) {
        throw new Error('Response body is not readable');
      }

      let fullResponse = '';
      let buffer = '';

      while (true) {
        const { done, value } = await reader.read();

        if (done) break;

        buffer += decoder.decode(value, { stream: true });
        const events = buffer.split('\n\n');
        buffer = events.pop() ?? '';

        if (fullResponse === '' && buffer.length > 0) {
          setIsLoading(false);
        }

        for (const event of events) {
          const lines = event.split('\n');
          let eventName = 'message';
          let data = '';

          for (const line of lines) {
            if (line.startsWith('event:')) {
              eventName = line.slice(6).trim();
            } else if (line.startsWith('data:')) {
              const chunk = line.slice(5);
              // According to SSE spec, multiple data lines should be concatenated
              // The first line has "data:" prefix removed, subsequent lines don't
              data += chunk;
            }
          }

          if (eventName === 'done' || data === '[DONE]') {
            continue;
          }

          if (data) {
            fullResponse += data;
            setMessages((prev) =>
              prev.map((msg) =>
                msg.id === aiMessageId ? { ...msg, content: fullResponse } : msg
              )
            );
          }
        }
      }

    } catch (error) {
      console.error('Chat error:', error);
      setMessages((prev) => prev.map((msg) => 
        msg.id === aiMessageId 
          ? { ...msg, content: 'Failed to connect to server. Please ensure the backend is running at http://127.0.0.1:8080' }
          : msg
      ));
    } finally {
      setIsLoading(false);
    }
  };

  const handleKeyPress = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSendMessage();
    }
  };

  const clearChat = () => {
    setMessages([]);
  };

  return (
    <div className="min-h-screen bg-gray-950 text-gray-100">
      {/* Header */}
      <header className="border-b border-gray-800 bg-gray-900 px-6 py-4">
        <div className="mx-auto flex max-w-7xl items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="flex items-center justify-center rounded-lg bg-gradient-to-br from-blue-600 to-purple-600 p-2">
              <Brain className="h-6 w-6 text-white" />
            </div>
            <div>
              <h1 className="text-2xl font-bold text-white">ExamNexus</h1>
              <p className="text-sm text-gray-400">AI-Powered Study Assistant</p>
            </div>
          </div>
          <div className="flex items-center gap-2 text-sm text-gray-400">
            <BookOpen className="h-4 w-4" />
            <span>Learn Smarter, Not Harder</span>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main className="mx-auto max-w-7xl px-6 py-8">
        <div className="grid gap-6 lg:grid-cols-2 lg:gap-8">
          {/* Left Column - Document Management */}
          <div className="flex h-[600px] flex-col rounded-xl bg-gray-900 p-6 shadow-lg border border-gray-800">
            <div className="mb-4">
              <h2 className="text-xl font-semibold text-white">Document Management</h2>
              <p className="text-sm text-gray-400">Upload your study materials (PDF)</p>
            </div>

            <div
              className={`flex-1 rounded-lg border-2 border-dashed p-6 transition-all ${
                isDragging
                  ? 'border-blue-500 bg-blue-950/20'
                  : 'border-gray-700 bg-gray-950'
              }`}
              onDragOver={handleDragOver}
              onDragLeave={handleDragLeave}
              onDrop={handleDrop}
            >
              {!file ? (
                <div className="flex h-full flex-col items-center justify-center">
                  <Upload className="mb-4 h-12 w-12 text-gray-600" />
                  <p className="mb-2 text-center text-sm text-gray-400">
                    Drag and drop your PDF here, or
                  </p>
                  <label className="cursor-pointer">
                    <span className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-blue-700">
                      Browse Files
                    </span>
                    <input
                      type="file"
                      accept="application/pdf"
                      onChange={handleFileSelect}
                      className="hidden"
                    />
                  </label>
                </div>
              ) : (
                <div className="flex h-full flex-col">
                  <div className="mb-4 flex items-center justify-between rounded-lg bg-gray-800 p-4">
                    <div className="flex items-center gap-3">
                      <FileText className="h-8 w-8 text-blue-500" />
                      <div className="flex-1">
                        <p className="text-sm font-medium text-white">{file.name}</p>
                        <p className="text-xs text-gray-400">
                          {(file.size / 1024 / 1024).toFixed(2)} MB
                        </p>
                      </div>
                    </div>
                    <button
                      onClick={handleClearFile}
                      className="rounded-full p-2 text-gray-400 transition-colors hover:bg-gray-700 hover:text-gray-200"
                    >
                      <X size={20} />
                    </button>
                  </div>

                  <button
                    onClick={handleUpload}
                    disabled={uploading}
                    className="mt-auto w-full rounded-lg bg-blue-600 px-4 py-3 text-sm font-medium text-white transition-colors hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50"
                  >
                    {uploading ? (
                      <span className="flex flex-col items-center justify-center gap-1">
                        <span className="flex items-center gap-2">
                          <Loader2 className="h-4 w-4 animate-spin" />
                          {uploadProgress || 'Processing...'}
                        </span>
                      </span>
                    ) : (
                      'Upload Document'
                    )}
                  </button>
                </div>
              )}
            </div>

            {uploadStatus === 'success' && (
              <div className="mt-4 flex items-center gap-2 rounded-lg bg-emerald-950/30 p-3 text-emerald-400 border border-emerald-900">
                <CheckCircle size={20} />
                <p className="text-sm">Document uploaded successfully!</p>
              </div>
            )}

            {uploadStatus === 'error' && (
              <div className="mt-4 flex items-center gap-2 rounded-lg bg-red-950/30 p-3 text-red-400 border border-red-900">
                <AlertCircle size={20} />
                <p className="text-sm">{errorMessage}</p>
              </div>
            )}
          </div>

          {/* Right Column - Chat Interface */}
          <div className="flex h-[600px] flex-col rounded-xl bg-gray-900 p-6 shadow-lg border border-gray-800">
            <div className="mb-4 flex items-center justify-between">
              <div>
                <h2 className="text-xl font-semibold text-white">Study Chat</h2>
                <p className="text-sm text-gray-400">Ask questions about your uploaded documents</p>
              </div>
              {messages.length > 0 && (
                <button
                  onClick={clearChat}
                  className="rounded-lg px-3 py-1.5 text-sm font-medium text-gray-400 transition-colors hover:bg-gray-800 hover:text-gray-200"
                >
                  Clear Chat
                </button>
              )}
            </div>

            <div className="flex-1 overflow-y-auto rounded-lg bg-gray-950 p-4">
              {messages.length === 0 ? (
                <div className="flex h-full flex-col items-center justify-center text-center">
                  <Sparkles className="mb-4 h-16 w-16 text-gray-700" />
                  <h3 className="mb-2 text-lg font-medium text-white">
                    Start Your Study Session
                  </h3>
                  <p className="text-sm text-gray-400">
                    Upload a PDF document and ask questions to get AI-powered answers
                  </p>
                </div>
              ) : (
                <div className="space-y-4">
                  {messages.map((message) => (
                    <div
                      key={message.id}
                      className={`flex ${message.isUser ? 'justify-end' : 'justify-start'}`}
                    >
                      <div
                        className={`flex max-w-[85%] gap-3 ${
                          message.isUser ? 'flex-row-reverse' : 'flex-row'
                        }`}
                      >
                        <div
                          className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full ${
                            message.isUser
                              ? 'bg-blue-600 text-white'
                              : 'bg-purple-600 text-white'
                          }`}
                        >
                          {message.isUser ? (
                            <span className="text-sm font-bold">U</span>
                          ) : (
                            <Brain size={20} />
                          )}
                        </div>
                        <div
                          className={`flex flex-col ${
                            message.isUser ? 'items-end' : 'items-start'
                          }`}
                        >
                          <div
                            className={`rounded-2xl px-4 py-3 overflow-hidden ${
                              message.isUser
                                ? 'bg-blue-600 text-white'
                                : 'bg-gray-800 text-gray-100'
                            }`}
                          >
                            {message.isUser ? (
                              <p className="whitespace-pre-wrap break-words text-sm leading-relaxed">
                                {message.content}
                              </p>
                            ) : (
                              <div className="markdown-content text-sm leading-relaxed">
                                <ReactMarkdown>
                                  {message.content}
                                </ReactMarkdown>
                              </div>
                            )}
                          </div>
                          <span className="mt-1 text-xs text-gray-500">
                            {message.timestamp}
                          </span>
                        </div>
                      </div>
                    </div>
                  ))}
                  {isLoading && (
                    <div className="flex items-center gap-2 text-gray-400">
                      <Loader2 className="h-4 w-4 animate-spin" />
                      <span className="text-sm">Thinking...</span>
                    </div>
                  )}
                  <div ref={messagesEndRef} />
                </div>
              )}
            </div>

            <div className="mt-4 flex gap-2">
              <textarea
                value={input}
                onChange={(e) => setInput(e.target.value)}
                onKeyPress={handleKeyPress}
                placeholder="Type your question here..."
                disabled={isLoading}
                className="flex-1 resize-none rounded-lg border border-gray-700 bg-gray-800 px-4 py-3 text-sm text-white placeholder-gray-500 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500/20 disabled:opacity-50"
                rows={2}
              />
              <button
                onClick={handleSendMessage}
                disabled={!input.trim() || isLoading}
                className="flex h-auto items-center justify-center rounded-lg bg-blue-600 px-4 py-3 text-white transition-colors hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50"
              >
                {isLoading ? (
                  <Loader2 className="h-5 w-5 animate-spin" />
                ) : (
                  <Send className="h-5 w-5" />
                )}
              </button>
            </div>
          </div>
        </div>

        {/* Info Section */}
        <div className="mt-8 rounded-xl bg-gradient-to-r from-blue-950/30 to-purple-950/30 p-6 border border-gray-800">
          <h3 className="mb-3 text-lg font-semibold text-white">How to Use ExamNexus</h3>
          <ul className="space-y-2 text-sm text-gray-300">
            <li className="flex items-start gap-2">
              <span className="mt-1 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-blue-600 text-xs font-bold text-white">
                1
              </span>
              <span>
                Upload your study materials as PDF files using the drag-and-drop zone
              </span>
            </li>
            <li className="flex items-start gap-2">
              <span className="mt-1 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-blue-600 text-xs font-bold text-white">
                2
              </span>
              <span>
                Wait for the document to be processed and stored in the vector database
              </span>
            </li>
            <li className="flex items-start gap-2">
              <span className="mt-1 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-blue-600 text-xs font-bold text-white">
                3
              </span>
              <span>
                Ask questions about your documents in the chat interface and get AI-powered answers
              </span>
            </li>
          </ul>
        </div>
      </main>

      {/* Footer */}
      <footer className="mt-12 border-t border-gray-800 bg-gray-900 px-6 py-4">
        <div className="mx-auto max-w-7xl text-center text-sm text-gray-400">
          <p>© 2026 ExamNexus. Built with React, TypeScript, and Spring AI.</p>
        </div>
      </footer>
    </div>
  );
};

export default App;
