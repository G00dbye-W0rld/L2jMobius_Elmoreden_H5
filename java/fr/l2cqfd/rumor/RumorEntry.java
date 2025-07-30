package fr.l2cqfd.rumor;

public class RumorEntry {
	public String _playerName;
	public String _text;
	public String _tag;
	public String _importance;
	public long _timestamp;
	
	
	public RumorEntry(String playerName, String text, String tag, String importance, long timestamp) {
		_playerName = playerName;
		_text = text;
		_tag = tag;
		_importance = importance;
		_timestamp = timestamp;
	}
}
